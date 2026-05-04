# Implementation Plan: mcp-git-onprem

## Stack

- Java 25, Maven 3
- `jackson-databind` — JSON (MCP protocol + GitLab API responses)
- `org.eclipse.jgit` — Local clone/checkout (no shelling out to git)
- `logback-classic` — Logging to **stderr** (stdout is reserved for MCP protocol)
- `maven-shade-plugin` — Fat JAR for deployment
- **No MCP SDK, no gitlab4j** — both have version instability risk; the protocol is simple enough to implement directly

---

## Project Layout

```
mcp-git-onprem/
├── pom.xml
├── README.md
├── implementation.md
├── .gitignore
├── .aiexclude
└── src/
    ├── main/
    │   ├── java/com/onprem/mcp/git/
    │   │   ├── McpGitServer.java          ← stdin/stdout JSON-RPC 2.0 dispatcher
    │   │   ├── config/
    │   │   │   └── GitLabConfig.java      ← record: GITLAB_URL, GITLAB_TOKEN, GIT_CHECKOUT_DIR
    │   │   ├── gitlab/
    │   │   │   └── GitLabClient.java      ← Java HttpClient → GitLab REST API v4
    │   │   ├── local/
    │   │   │   └── LocalGitService.java   ← JGit clone / fetch+checkout
    │   │   └── tools/
    │   │       ├── McpTool.java           ← interface: getName, getDescription, getInputSchema, execute
    │   │       ├── AbstractTool.java      ← shared helpers (required/optional param extraction)
    │   │       ├── CheckoutRepositoryTool.java
    │   │       ├── CompareBranchesDetailedTool.java
    │   │       ├── CompareBranchesSummaryTool.java
    │   │       ├── CreateBranchTool.java
    │   │       ├── CommitChangesTool.java
    │   │       └── CreateReleaseNotesTool.java
    │   └── resources/
    │       └── logback.xml                ← all output to System.err
    └── test/
        └── java/com/onprem/mcp/git/
            ├── McpGitServerTest.java
            ├── config/
            │   └── GitLabConfigTest.java
            └── tools/
                ├── AbstractToolTest.java
                ├── CompareBranchesDetailedToolTest.java
                ├── CompareBranchesSummaryToolTest.java
                ├── CommitChangesToolTest.java
                └── CreateReleaseNotesToolTest.java
```

---

## Environment Variables

| Variable | Required | Purpose |
|---|---|---|
| `GITLAB_URL` | Yes | Base URL, e.g. `https://gitlab.corp.com` |
| `GITLAB_TOKEN` | Yes | Personal access token |
| `GIT_CHECKOUT_DIR` | No | Default base path for checkouts (default: `~/git-checkouts`) |

---

## MCP Protocol (stdio, JSON-RPC 2.0)

`McpGitServer` reads newline-delimited JSON from stdin and writes responses to stdout.

Handled methods:

- `initialize` → server info + `tools` capability
- `notifications/*` → silently ignored (no response for notifications)
- `tools/list` → array of all 6 tools with JSON Schema
- `tools/call` → dispatches to tool, wraps result in `content[{type:text}]`
- `ping` → empty result

Error codes returned:

| Code | Trigger |
|---|---|
| `-32700` | `JsonParseException` — malformed JSON on stdin |
| `-32601` | Unknown method or unknown tool name |
| `-32603` | Any other unhandled exception inside the dispatcher |

When a *known* tool throws at runtime, the error is captured inside the result object (`isError: true`, `content[0].text` = message) rather than as a top-level JSON-RPC error, so the client always receives a well-formed `tools/call` response.

---

## The 6 Tools

### 1. `checkout_repository`

- Inputs: `project_path`, `branch`, `target_directory?`
- If `target_directory/.git` exists → `git fetch` + `git checkout branch` (JGit)
- Otherwise → `git clone --branch branch {GITLAB_URL}/{project_path}.git` (JGit)
- Auth: `UsernamePasswordCredentialsProvider("oauth2", GITLAB_TOKEN)`

### 2. `compare_branches_detailed`

- Inputs: `project_path`, `source_branch`, `target_branch`
- `GET /api/v4/projects/:encoded_path/repository/compare?from=target&to=source`
- Returns Markdown: commit list (sha, title, author, date) + per-file unified diffs

### 3. `compare_branches_summary`

- Inputs: same as (2)
- Same GitLab endpoint, different formatter
- Returns Markdown: aggregate stats (N commits, X files changed, +Y/-Z lines), per-file stat table

### 4. `create_branch`

- Inputs: `project_path`, `branch_name`, `ref`
- `POST /api/v4/projects/:encoded_path/repository/branches` `{branch, ref}`
- Returns: new branch name, commit SHA, web URL

### 5. `commit_changes`

- Inputs: `project_path`, `branch`, `commit_message`, `actions[]`
- Each action: `{action: create|update|delete|move, file_path, content?, previous_path?}`
- Auto-generates commit description with one semicolon-separated clause per action type: `"1 file created — new.java; 2 files updated — a.java, b.java; 1 file deleted — old.java"`
- Each of `create`, `update`, `delete`, `move` has its own bucket; `move` produces a separate `"N files moved — …"` clause, it is not folded into `update`
- `POST /api/v4/projects/:encoded_path/repository/commits`
- Returns: commit SHA, web URL

### 6. `create_release_notes`

- Inputs: `project_path`, `branch`, `base_branch`, `release_version?`, `commit_to_branch?`, `release_notes_path?`
- `GET .../compare?from=base_branch&to=branch` → all commits on branch since divergence
- Formats Markdown: version header, commit list, authors, date range
- If `commit_to_branch=true`: commits the file back to the branch
- Returns: generated Markdown content

---

## Unit Tests

### Test Dependencies

- `org.junit.jupiter:junit-jupiter:5.11.0` — JUnit 5
- `org.assertj:assertj-core:3.26.3` — fluent assertions
- No Mockito — formatters are pure functions; the dispatcher uses a `McpTool` interface that test doubles can implement inline

**Total: 59 tests across 7 test classes.**

### Design Constraints for Testability

Two deliberate design choices make the business logic testable without any network or filesystem I/O:

1. **Pure formatters.** Each tool's Markdown output logic is a package-private `static` method (`formatDetailedComparison`, `formatSummary`, `buildCommitDescription`, `formatReleaseNotes`) that takes a `JsonNode` and returns a `String`. Tests call these directly with hand-built `ObjectNode` fixtures.

2. **`GitLabConfig.from(Map)`** — a package-private factory overload that accepts an arbitrary `Map<String, String>` instead of `System.getenv()`. `GitLabConfigTest` calls this directly, avoiding any need to set real environment variables.

### Test Layout

```
src/test/java/com/onprem/mcp/git/
├── McpGitServerTest.java
├── config/
│   └── GitLabConfigTest.java
└── tools/
    ├── AbstractToolTest.java
    ├── CompareBranchesDetailedToolTest.java
    ├── CompareBranchesSummaryToolTest.java
    ├── CommitChangesToolTest.java
    └── CreateReleaseNotesToolTest.java
```

### Test Coverage by Class

**`GitLabConfigTest`** — calls `GitLabConfig.from(Map)` directly

| Scenario | Assert |
|---|---|
| All fields present | values loaded correctly |
| URL with trailing slash(es) | all slashes stripped |
| `GIT_CHECKOUT_DIR` absent | defaults to `~/git-checkouts` |
| `GITLAB_URL` absent | `IllegalStateException` |
| `GITLAB_URL` blank | `IllegalStateException` |
| `GITLAB_TOKEN` absent | `IllegalStateException` |
| `GITLAB_TOKEN` blank | `IllegalStateException` |

**`AbstractToolTest`**

| Scenario | Assert |
|---|---|
| `getRequired` — field present | returns value |
| `getRequired` — field missing | `IllegalArgumentException` |
| `getRequired` — JSON null | `IllegalArgumentException` |
| `getRequired` — params null | `IllegalArgumentException` |
| `getOptional` — field present | returns value |
| `getOptional` — field missing | returns default |
| `getOptional` — JSON null | returns default |
| `getOptional` — params null | returns default |
| `getOptionalBool` — field present | returns boolean value |
| `getOptionalBool` — field missing | returns default |

**`CompareBranchesDetailedToolTest`** — tests `formatDetailedComparison(JsonNode)` directly

| Scenario | Assert |
|---|---|
| Empty commits + empty diffs | "No commits" message in output |
| N commits | each commit appears with sha, title, author, date (yyyy-MM-dd) |
| New file diff | prefixed with `+` label |
| Deleted file diff | prefixed with `-` label |
| Renamed file diff | shows old → new path |
| Modified file diff | diff block in fenced ```diff code block |

**`CompareBranchesSummaryToolTest`** — tests `formatSummary(JsonNode)` directly

| Scenario | Assert |
|---|---|
| Empty comparison | "No commits" message |
| N commits, M files | totals correct in output |
| Diff node with additions/deletions | per-file stat table row present |

**`CommitChangesToolTest`** — tests `buildCommitDescription(JsonNode actions)` directly

| Scenario | Assert |
|---|---|
| Single `create` | `"1 file created — path/to/file"` |
| Single `update` | `"1 file updated — …"` |
| Single `delete` | `"1 file deleted — …"` |
| Single `move` | `"1 file moved — …"` (own clause, not folded into update) |
| Multiple files of same type | count noun: `"3 files created — a, b, c"` |
| Mixed create/update/delete | three semicolon-separated clauses |
| Zero actions | empty string, no exception |
| Unknown action type | no exception (falls into its own bucket via `computeIfAbsent`) |

**`CreateReleaseNotesToolTest`** — tests `formatReleaseNotes(String version, JsonNode commits)` directly

| Scenario | Assert |
|---|---|
| No commits | "No changes found" message |
| N commits | version header present |
| N commits | each commit title appears |
| Multiple authors | all author names listed in summary |
| Date range | earliest and latest authored dates present |

**`McpGitServerTest`** — drives the dispatcher via `StringReader`/`StringWriter`; real tools replaced with inline `McpTool` lambda test doubles

| Scenario | Assert |
|---|---|
| `initialize` | `result.protocolVersion = "2024-11-05"`, `result.serverInfo.name = "mcp-git-onprem"` |
| `tools/list` | `result.tools` array present; names match registered stubs |
| `tools/call` — known tool | `result.content[0].text` equals tool return value |
| `tools/call` — tool throws | `result.isError = true`; `content[0].text` contains exception message |
| `tools/call` — unknown tool | top-level `error.code = -32601` (not `isError`) |
| `notifications/initialized` | no JSON line written to output |
| `ping` | `result` is an empty object |
| Malformed JSON | top-level `error.code = -32700` |
| Unknown method | top-level `error.code = -32601` |
| Request id preserved | response `id` matches request `id` |

---

## Java 25 Usage

| Feature | Where used |
|---|---|
| **Records** | `GitLabConfig` — immutable value type with compact constructor |
| **Text blocks** | All 6 tool `getInputSchema()` methods (JSON schemas) and Markdown output templates in `CreateBranchTool`, `CommitChangesTool` |
| **Text block `.formatted()`** | Markdown result strings interpolated with live values from API responses |
| **Switch expressions** | `McpGitServer.run()` — method dispatch on the JSON-RPC method string |

---

## Build & Run

### Maven

```bash
mvn package
# fat JAR: target/mcp-git-onprem-1.0.0.jar  (shade plugin replaces original)
# original thin JAR saved as: target/original-mcp-git-onprem-1.0.0.jar

java -jar target/mcp-git-onprem-1.0.0.jar
```

### Gradle

```bash
./gradlew build
# fat JAR: build/libs/mcp-git-onprem-1.0.0.jar

java -jar build/libs/mcp-git-onprem-1.0.0.jar
```

Run tests only:

```bash
./gradlew test
```

The Gradle build uses the Shadow plugin (`com.gradleup.shadow`) to produce a fat JAR with the same structure as Maven Shade. The `gradle/wrapper/` files are checked in, so no local Gradle installation is required — `./gradlew` bootstraps automatically.

### Standalone — Claude Code `.mcp.json`

```json
{
  "mcpServers": {
    "gitlab": {
      "command": "java",
      "args": ["-jar", "/path/to/mcp-git-onprem-1.0.0.jar"],
      "env": {
        "GITLAB_URL": "https://gitlab.corp.com",
        "GITLAB_TOKEN": "glpat-..."
      }
    }
  }
}
```

### Standalone — Gemini CLI `.gemini/settings.json`

```json
{
  "mcpServers": {
    "gitlab": {
      "command": "java",
      "args": ["-jar", "/path/to/mcp-git-onprem-1.0.0.jar"],
      "env": {
        "GITLAB_URL": "https://gitlab.corp.com",
        "GITLAB_TOKEN": "glpat-..."
      },
      "timeout": 60000
    }
  }
}
```

### Docker

```dockerfile
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY target/mcp-git-onprem-1.0.0.jar server.jar
ENV GIT_CHECKOUT_DIR=/checkouts
RUN mkdir -p /checkouts
ENTRYPOINT ["java", "-jar", "server.jar"]
```

```bash
docker build -t mcp-git-onprem:1.0.0 .
docker run -i \
  -e GITLAB_URL=https://gitlab.corp.com \
  -e GITLAB_TOKEN=glpat-... \
  -v /home/you/checkouts:/checkouts \
  mcp-git-onprem:1.0.0
```

`-i` is required — the MCP stdio transport reads from stdin.

---

## Key Tradeoffs

| Decision | Choice | Alternative | Reason |
|---|---|---|---|
| MCP protocol | Direct JSON-RPC | MCP Java SDK | SDK artifact coordinates unstable across versions |
| GitLab API | Java HttpClient | gitlab4j-api | v5/v6 have breaking API differences; HttpClient ships with Java |
| Local git | JGit | `Process("git")` | JGit is typesafe and portable; shelling out requires git on PATH |
| Fat JAR (Maven) | maven-shade-plugin | Docker image | Simpler deployment; user controls runtime |
| Fat JAR (Gradle) | com.gradleup.shadow | maven-shade-plugin | GradleUp fork supports Gradle 9; same output as Shade |
