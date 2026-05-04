# mcp-git-onprem

An MCP (Model Context Protocol) server that gives Claude direct access to an on-premises GitLab instance. It exposes six tools covering the full development lifecycle: checkout, branch comparison, branch creation, committing changes, and release note generation.

The server speaks JSON-RPC 2.0 over stdio — no framework, no SDK, no external protocol dependency. It connects to GitLab via the REST API v4 and performs local git operations via JGit.

---

## Overview

### What it does

| Tool | What it calls |
|---|---|
| `checkout_repository` | JGit clone / fetch+checkout |
| `compare_branches_detailed` | GitLab `/repository/compare` → full unified diffs |
| `compare_branches_summary` | GitLab `/repository/compare` → aggregate stats table |
| `create_branch` | GitLab `/repository/branches` POST |
| `commit_changes` | GitLab `/repository/commits` POST with auto-generated description |
| `create_release_notes` | GitLab `/repository/compare` → Markdown file, optionally committed |

### Design decisions

- **No MCP SDK.** The protocol is three JSON-RPC methods (`initialize`, `tools/list`, `tools/call`). Implementing it directly avoids SDK version churn and gives a single dependency budget of zero for the protocol layer.
- **No gitlab4j.** The GitLab REST API v4 is called via Java's built-in `HttpClient`. This eliminates the v5/v6 breaking-change risk and keeps the JAR small.
- **JGit for local operations.** Avoids shelling out to `git` and requiring it on `PATH`.
- **stdout is sacred.** All logging goes to `System.err` via logback. `System.out` carries only MCP protocol traffic.
- **Formatters are pure functions.** Each tool's Markdown output is a package-private static method taking `JsonNode` and returning `String`. No I/O → directly unit-testable without mocks.

---

## Code hierarchy

```
mcp-git-onprem/
├── pom.xml                                        Maven build, shade plugin → fat JAR
├── build.gradle                                   Gradle build, Shadow plugin → fat JAR
├── settings.gradle                                Gradle project name
├── gradlew / gradlew.bat                          Gradle wrapper scripts (no local install needed)
├── gradle/wrapper/                                Gradle wrapper JAR + properties (pins 9.4.1)
└── src/
    ├── main/
    │   ├── java/com/onprem/mcp/git/
    │   │   ├── McpGitServer.java                  Entry point; JSON-RPC dispatcher (stdio)
    │   │   ├── config/
    │   │   │   └── GitLabConfig.java              Record: GITLAB_URL, GITLAB_TOKEN, GIT_CHECKOUT_DIR
    │   │   ├── gitlab/
    │   │   │   └── GitLabClient.java              HttpClient wrapper for GitLab REST API v4
    │   │   ├── local/
    │   │   │   └── LocalGitService.java           JGit clone / fetch+checkout
    │   │   └── tools/
    │   │       ├── McpTool.java                   Interface: getName, getDescription, getInputSchema, execute
    │   │       ├── AbstractTool.java              Base class: schema(), getRequired(), getOptional()
    │   │       ├── CheckoutRepositoryTool.java
    │   │       ├── CompareBranchesDetailedTool.java
    │   │       ├── CompareBranchesSummaryTool.java
    │   │       ├── CreateBranchTool.java
    │   │       ├── CommitChangesTool.java
    │   │       └── CreateReleaseNotesTool.java
    │   └── resources/
    │       └── logback.xml                        Logs to System.err only
    └── test/
        └── java/com/onprem/mcp/git/
            ├── McpGitServerTest.java              Dispatcher: routing, error codes, request/response shape
            ├── config/
            │   └── GitLabConfigTest.java          Env var validation, URL normalisation
            └── tools/
                ├── AbstractToolTest.java
                ├── CompareBranchesDetailedToolTest.java
                ├── CompareBranchesSummaryToolTest.java
                ├── CommitChangesToolTest.java
                └── CreateReleaseNotesToolTest.java
```

### Architecture

```mermaid
graph TD
    Claude["Claude (MCP client)"]

    subgraph Server["mcp-git-onprem (this process)"]
        Dispatcher["McpGitServer\nJSON-RPC dispatcher\n(stdio)"]
        Config["GitLabConfig\nrecord"]

        subgraph Tools["tools/"]
            T1["CheckoutRepositoryTool"]
            T2["CompareBranchesDetailedTool"]
            T3["CompareBranchesSummaryTool"]
            T4["CreateBranchTool"]
            T5["CommitChangesTool"]
            T6["CreateReleaseNotesTool"]
        end

        GitLabClient["GitLabClient\nHttpClient → REST API v4"]
        LocalGit["LocalGitService\nJGit"]
    end

    GitLab["On-prem GitLab\n(GITLAB_URL)"]
    Disk["Local filesystem\n(GIT_CHECKOUT_DIR)"]

    Claude -- "JSON-RPC over stdio" --> Dispatcher
    Dispatcher -- "tools/call" --> Tools
    Config -- "url + token" --> GitLabClient
    Config -- "url + token + base dir" --> LocalGit

    T1 --> LocalGit
    T2 & T3 & T4 & T5 & T6 --> GitLabClient
    T6 -. "commit_to_branch=true" .-> GitLabClient

    GitLabClient -- "HTTPS + PRIVATE-TOKEN" --> GitLab
    LocalGit -- "HTTPS oauth2 + token" --> GitLab
    LocalGit -- "clone / checkout" --> Disk
```

### Class relationships

```mermaid
classDiagram
    class McpTool {
        <<interface>>
        +getName() String
        +getDescription() String
        +getInputSchema() JsonNode
        +execute(JsonNode) String
    }

    class AbstractTool {
        <<abstract>>
        #MAPPER ObjectMapper
        #schema(String) JsonNode
        #getRequired(JsonNode, String) String
        #getOptional(JsonNode, String, String) String
        #getOptionalBool(JsonNode, String, bool) bool
    }

    class McpGitServer {
        +main(String[])
        ~run(List~McpTool~, BufferedReader, PrintWriter)
    }

    class GitLabConfig {
        <<record>>
        +gitLabUrl() String
        +accessToken() String
        +defaultCheckoutBase() String
        +fromEnvironment() GitLabConfig
        ~from(Map) GitLabConfig
    }

    class GitLabClient {
        +getProject(String) JsonNode
        +compare(String, String, String) JsonNode
        +getCommits(String, String, int) List~JsonNode~
        +createBranch(String, String, String) JsonNode
        +createCommit(String, String, String, JsonNode) JsonNode
    }

    class LocalGitService {
        +checkout(String, String, String) String
    }

    McpTool <|.. AbstractTool
    AbstractTool <|-- CheckoutRepositoryTool
    AbstractTool <|-- CompareBranchesDetailedTool
    AbstractTool <|-- CompareBranchesSummaryTool
    AbstractTool <|-- CreateBranchTool
    AbstractTool <|-- CommitChangesTool
    AbstractTool <|-- CreateReleaseNotesTool

    McpGitServer --> McpTool
    McpGitServer --> GitLabConfig
    CheckoutRepositoryTool --> LocalGitService
    CheckoutRepositoryTool --> GitLabConfig
    CompareBranchesDetailedTool --> GitLabClient
    CompareBranchesSummaryTool --> GitLabClient
    CreateBranchTool --> GitLabClient
    CommitChangesTool --> GitLabClient
    CreateReleaseNotesTool --> GitLabClient
    GitLabClient --> GitLabConfig
    LocalGitService --> GitLabConfig
```

---

## Environment variables

| Variable | Required | Description |
|---|---|---|
| `GITLAB_URL` | Yes | Base URL of the GitLab instance, e.g. `https://gitlab.corp.com` |
| `GITLAB_TOKEN` | Yes | Personal access token with `api` scope |
| `GIT_CHECKOUT_DIR` | No | Base directory for local checkouts. Defaults to `~/git-checkouts` |

---

## Standalone usage

### 1. Build

**Maven:**

```bash
mvn package
# produces target/mcp-git-onprem-1.0.0.jar (fat JAR with all dependencies)
```

**Gradle** (wrapper included — no local install required):

```bash
./gradlew build
# produces build/libs/mcp-git-onprem-1.0.0.jar (fat JAR with all dependencies)
```

### 2. Test the server manually

```bash
export GITLAB_URL=https://gitlab.corp.com
export GITLAB_TOKEN=glpat-xxxxxxxxxxxxxxxxxxxx

echo '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}' \
  | java -jar target/mcp-git-onprem-1.0.0.jar
```

### 3. Wire into Claude Code

Add to your project's `.mcp.json` (or `~/.claude/mcp.json` for global use):

```json
{
  "mcpServers": {
    "gitlab": {
      "command": "java",
      "args": ["-jar", "/absolute/path/to/mcp-git-onprem-1.0.0.jar"],
      "env": {
        "GITLAB_URL": "https://gitlab.corp.com",
        "GITLAB_TOKEN": "glpat-xxxxxxxxxxxxxxxxxxxx",
        "GIT_CHECKOUT_DIR": "/home/you/checkouts"
      }
    }
  }
}
```

### 4. Wire into Claude Desktop

Add to `~/Library/Application Support/Claude/claude_desktop_config.json` (macOS) or `%APPDATA%\Claude\claude_desktop_config.json` (Windows):

```json
{
  "mcpServers": {
    "gitlab": {
      "command": "java",
      "args": ["-jar", "/absolute/path/to/mcp-git-onprem-1.0.0.jar"],
      "env": {
        "GITLAB_URL": "https://gitlab.corp.com",
        "GITLAB_TOKEN": "glpat-xxxxxxxxxxxxxxxxxxxx"
      }
    }
  }
}
```

---

## Docker usage

### Dockerfile

```dockerfile
FROM eclipse-temurin:25-jre

WORKDIR /app
# Maven: target/mcp-git-onprem-1.0.0.jar   Gradle: build/libs/mcp-git-onprem-1.0.0.jar
COPY target/mcp-git-onprem-1.0.0.jar server.jar

# GIT_CHECKOUT_DIR inside the container; mount a host volume if you need
# local checkout files to persist or be visible outside the container
ENV GIT_CHECKOUT_DIR=/checkouts
RUN mkdir -p /checkouts

ENTRYPOINT ["java", "-jar", "server.jar"]
```

### Build and run

```bash
# Build the fat JAR first (Maven or Gradle)
mvn package
# or: ./gradlew build && cp build/libs/mcp-git-onprem-1.0.0.jar target/

# Build the image
docker build -t mcp-git-onprem:1.0.0 .

# Run (stdio transport requires -i)
docker run -i \
  -e GITLAB_URL=https://gitlab.corp.com \
  -e GITLAB_TOKEN=glpat-xxxxxxxxxxxxxxxxxxxx \
  -v /home/you/checkouts:/checkouts \
  mcp-git-onprem:1.0.0
```

### `.mcp.json` for Docker

```json
{
  "mcpServers": {
    "gitlab": {
      "command": "docker",
      "args": [
        "run", "--rm", "-i",
        "-e", "GITLAB_URL",
        "-e", "GITLAB_TOKEN",
        "-v", "/home/you/checkouts:/checkouts",
        "mcp-git-onprem:1.0.0"
      ],
      "env": {
        "GITLAB_URL": "https://gitlab.corp.com",
        "GITLAB_TOKEN": "glpat-xxxxxxxxxxxxxxxxxxxx"
      }
    }
  }
}
```

> `-e GITLAB_URL` without a value passes the variable from the host environment into the container. `-i` keeps stdin open, which is required for the MCP stdio transport.

---

## Gemini CLI usage

[Gemini CLI](https://github.com/google-gemini/gemini-cli) is Google's open-source AI agent that supports MCP servers with the same stdio transport used here.

### Install Gemini CLI

```bash
npm install -g @google/gemini-cli
gemini   # authenticate on first run
```

### Wire into Gemini CLI (standalone JAR)

Gemini CLI reads MCP server config from `.gemini/settings.json` in the project directory, or from `~/.gemini/settings.json` globally.

```json
{
  "mcpServers": {
    "gitlab": {
      "command": "java",
      "args": ["-jar", "/absolute/path/to/mcp-git-onprem-1.0.0.jar"],
      "env": {
        "GITLAB_URL": "https://gitlab.corp.com",
        "GITLAB_TOKEN": "glpat-xxxxxxxxxxxxxxxxxxxx",
        "GIT_CHECKOUT_DIR": "/home/you/checkouts"
      },
      "timeout": 60000
    }
  }
}
```

`timeout` is in milliseconds (default 600 000). Lower it if you want faster failure on a network partition.

### Wire into Gemini CLI (Docker)

```json
{
  "mcpServers": {
    "gitlab": {
      "command": "docker",
      "args": [
        "run", "--rm", "-i",
        "-e", "GITLAB_URL",
        "-e", "GITLAB_TOKEN",
        "-v", "/home/you/checkouts:/checkouts",
        "mcp-git-onprem:1.0.0"
      ],
      "env": {
        "GITLAB_URL": "https://gitlab.corp.com",
        "GITLAB_TOKEN": "glpat-xxxxxxxxxxxxxxxxxxxx"
      },
      "timeout": 60000
    }
  }
}
```

### Trust and tool confirmation

By default Gemini CLI prompts before executing each tool call. To suppress confirmations (useful in scripts or when you fully trust the server):

```json
"trust": true
```

Add it inside the `"gitlab": { ... }` block. Use with caution — it bypasses all per-call approval prompts.

### Gemini API — Python SDK (experimental)

The `google-genai` Python SDK has experimental MCP support. It connects to the server as a subprocess and maps MCP tools to Gemini function calls automatically.

```python
import asyncio
import os
from mcp import ClientSession, StdioServerParameters
from mcp.client.stdio import stdio_client
from google import genai
from google.genai import types

server_params = StdioServerParameters(
    command="java",
    args=["-jar", "/absolute/path/to/mcp-git-onprem-1.0.0.jar"],
    env={
        "GITLAB_URL": os.environ["GITLAB_URL"],
        "GITLAB_TOKEN": os.environ["GITLAB_TOKEN"],
    },
)

async def main():
    client = genai.Client()
    async with stdio_client(server_params) as (read, write):
        async with ClientSession(read, write) as session:
            await session.initialize()
            response = await client.aio.models.generate_content(
                model="gemini-2.0-flash",
                contents="Compare branches feature/payment-gateway and main in platform/backend-service",
                config=types.GenerateContentConfig(
                    tools=[session],           # MCP session passed directly
                    temperature=0,
                ),
            )
            print(response.text)

asyncio.run(main())
```

**Install dependencies:**

```bash
pip install google-genai mcp
```

> MCP tool support in the Python SDK is experimental. Only MCP **tools** are supported — resources and prompts are ignored. Automatic function calling continues until the model stops issuing tool calls.

---

## Tool reference and examples

### `checkout_repository`

Clone a repository branch to a local directory. If the directory already contains a git repo, performs a fetch and checkout instead of a fresh clone.

**Parameters**

| Parameter | Required | Description |
|---|---|---|
| `project_path` | Yes | GitLab project path, e.g. `platform/backend-service` |
| `branch` | Yes | Branch name to checkout |
| `target_directory` | No | Local path. Defaults to `GIT_CHECKOUT_DIR/<project-name>` |

**Example — fresh clone**

```json
{
  "project_path": "platform/backend-service",
  "branch": "release/2.1.0"
}
```

*Result:*
```
Cloned 'platform/backend-service' branch 'release/2.1.0' → /home/you/checkouts/backend-service
```

**Example — checkout into a specific directory**

```json
{
  "project_path": "infra/terraform-modules",
  "branch": "feature/vpc-peering",
  "target_directory": "/tmp/terraform-work"
}
```

---

### `compare_branches_detailed`

Full diff between two branches: every commit with author and date, and every changed file with a unified diff block.

**Parameters**

| Parameter | Required | Description |
|---|---|---|
| `project_path` | Yes | GitLab project path |
| `source_branch` | Yes | The branch containing new changes |
| `target_branch` | Yes | The base branch to compare against |

**Example**

```json
{
  "project_path": "platform/backend-service",
  "source_branch": "feature/payment-gateway",
  "target_branch": "main"
}
```

*Result (truncated):*
```markdown
# Detailed Branch Comparison

**Project:** platform/backend-service
**Source:** `feature/payment-gateway`
**Target:** `main`

## Commits (3)

- **a1b2c3d** Add Stripe webhook handler — Jane Smith (2024-11-12)
- **e4f5g6h** Add payment service interface — Jane Smith (2024-11-10)
- **i7j8k9l** Add database migration for payments table — Bob Jones (2024-11-09)

## File Changes (5 files)

### + src/main/java/com/example/payment/StripeWebhookHandler.java *(new file)*
```diff
+package com.example.payment;
+
+public class StripeWebhookHandler { ...
```

### ~ src/main/resources/application.yml *(modified)*
```diff
-stripe.enabled: false
+stripe.enabled: true
+stripe.webhook-secret: ${STRIPE_WEBHOOK_SECRET}
```
```

---

### `compare_branches_summary`

Aggregate stats between two branches: commit count, total lines added/deleted, and a per-file table.

**Parameters**

| Parameter | Required | Description |
|---|---|---|
| `project_path` | Yes | GitLab project path |
| `source_branch` | Yes | The branch containing new changes |
| `target_branch` | Yes | The base branch to compare against |

**Example**

```json
{
  "project_path": "platform/backend-service",
  "source_branch": "release/2.1.0",
  "target_branch": "main"
}
```

*Result:*
```markdown
# Branch Comparison Summary

**Project:** platform/backend-service
**Source:** `release/2.1.0`
**Target:** `main`

## Summary

| Metric | Count |
|---|---|
| Commits | 14 |
| Files changed | 23 |
| Lines added | +487 |
| Lines deleted | -112 |

## Files Changed

| File | Status | +Lines | -Lines |
|---|---|---|---|
| src/main/java/com/example/payment/StripeWebhookHandler.java | added | +203 | -0 |
| src/main/resources/application.yml | modified | +3 | -1 |
| src/test/java/com/example/payment/StripeWebhookHandlerTest.java | added | +118 | -0 |
```

---

### `create_branch`

Create a new branch from any ref: branch name, tag, or commit SHA.

**Parameters**

| Parameter | Required | Description |
|---|---|---|
| `project_path` | Yes | GitLab project path |
| `branch_name` | Yes | Name of the new branch |
| `ref` | Yes | Source branch, tag, or commit SHA |

**Example — branch from a tag**

```json
{
  "project_path": "platform/backend-service",
  "branch_name": "hotfix/2.0.2-fix-null-auth",
  "ref": "v2.0.1"
}
```

*Result:*
```markdown
# Branch Created

**Project:** platform/backend-service
**Branch:** `hotfix/2.0.2-fix-null-auth`
**Commit:** `a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2`
**URL:** https://gitlab.corp.com/platform/backend-service/-/tree/hotfix/2.0.2-fix-null-auth
```

**Example — branch from main**

```json
{
  "project_path": "infra/terraform-modules",
  "branch_name": "feature/s3-lifecycle-rules",
  "ref": "main"
}
```

---

### `commit_changes`

Commit one or more file actions (create, update, delete, move) to a branch in a single atomic commit. The commit description is auto-generated from the list of actions and appended below the commit title.

**Parameters**

| Parameter | Required | Description |
|---|---|---|
| `project_path` | Yes | GitLab project path |
| `branch` | Yes | Target branch |
| `commit_message` | Yes | Commit title |
| `actions` | Yes | Array of file actions (see below) |

**Action fields**

| Field | Description |
|---|---|
| `action` | `create`, `update`, `delete`, or `move` |
| `file_path` | Path of the file to act on |
| `content` | File content (required for `create` and `update`) |
| `previous_path` | Original path (required for `move`) |

**Example — create a config file and update an existing one**

```json
{
  "project_path": "platform/backend-service",
  "branch": "feature/rate-limiting",
  "commit_message": "feat: add rate limiting configuration",
  "actions": [
    {
      "action": "create",
      "file_path": "config/rate-limiting.yml",
      "content": "rate-limiting:\n  enabled: true\n  requests-per-second: 100\n"
    },
    {
      "action": "update",
      "file_path": "src/main/resources/application.yml",
      "content": "spring:\n  config:\n    import: config/rate-limiting.yml\n"
    }
  ]
}
```

The commit is stored with the message:

```
feat: add rate limiting configuration

1 file created — config/rate-limiting.yml; 1 file updated — src/main/resources/application.yml
```

*Result:*
```markdown
# Commit Created

**SHA:** `d4e5f6a7b8c9d4e5f6a7b8c9d4e5f6a7b8c9d4e5`
**Title:** feat: add rate limiting configuration
**URL:** https://gitlab.corp.com/platform/backend-service/-/commit/d4e5f6a7...
```

**Example — delete a deprecated file**

```json
{
  "project_path": "platform/backend-service",
  "branch": "chore/remove-legacy-auth",
  "commit_message": "chore: remove legacy basic-auth filter",
  "actions": [
    {
      "action": "delete",
      "file_path": "src/main/java/com/example/auth/LegacyBasicAuthFilter.java"
    }
  ]
}
```

---

### `create_release_notes`

Generate Markdown release notes from all commits on a branch since it diverged from the base branch. Includes a change log, author list, and date range. Optionally commits the file back to the branch.

**Parameters**

| Parameter | Required | Default | Description |
|---|---|---|---|
| `project_path` | Yes | — | GitLab project path |
| `branch` | Yes | — | Release branch |
| `base_branch` | Yes | — | Branch to compare against, e.g. `main` |
| `release_version` | No | branch name | Version label for the header |
| `commit_to_branch` | No | `false` | If `true`, commits the file to the branch |
| `release_notes_path` | No | `RELEASE_NOTES.md` | Path of the file to create |

**Example — preview only**

```json
{
  "project_path": "platform/backend-service",
  "branch": "release/2.1.0",
  "base_branch": "main",
  "release_version": "v2.1.0"
}
```

*Result:*
```markdown
# Release Notes — v2.1.0

## Changes

- `a1b2c3d` Add Stripe webhook handler *(Jane Smith, 2024-11-12)*
- `e4f5g6h` Add payment service interface *(Jane Smith, 2024-11-10)*
- `i7j8k9l` Add database migration for payments table *(Bob Jones, 2024-11-09)*
- `l0m1n2o` Fix null pointer in auth token validation *(Bob Jones, 2024-11-08)*

## Summary

| | |
|---|---|
| Version | v2.1.0 |
| Commits | 4 |
| Authors | Jane Smith, Bob Jones |
| Date range | 2024-11-08 → 2024-11-12 |
```

**Example — generate and commit to branch**

```json
{
  "project_path": "platform/backend-service",
  "branch": "release/2.1.0",
  "base_branch": "main",
  "release_version": "v2.1.0",
  "commit_to_branch": true,
  "release_notes_path": "docs/releases/v2.1.0.md"
}
```

The Markdown content is returned, followed by a footer line:

```
---
*Committed as `f1a2b3c4...` — https://gitlab.corp.com/.../commit/f1a2b3c4*
```

---

## Running tests

**Maven:**

```bash
mvn test
```

**Gradle:**

```bash
./gradlew test
```

59 tests across 7 test classes. No network or git operations are performed — all tests exercise pure formatting logic, configuration parsing, and the MCP dispatcher via in-memory streams.
