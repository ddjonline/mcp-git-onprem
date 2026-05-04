package com.onprem.mcp.git.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.onprem.mcp.git.gitlab.GitLabClient;

import java.util.LinkedHashSet;
import java.util.Set;

public class CreateReleaseNotesTool extends AbstractTool {

    private final GitLabClient client;

    public CreateReleaseNotesTool(GitLabClient client) {
        this.client = client;
    }

    @Override
    public String getName() { return "create_release_notes"; }

    @Override
    public String getDescription() {
        return "Generate a Markdown release notes file for a branch based on commits since it diverged " +
               "from the base branch. Optionally commits the file back to the branch.";
    }

    @Override
    public JsonNode getInputSchema() {
        return schema("""
                {
                  "type": "object",
                  "properties": {
                    "project_path":       { "type": "string", "description": "GitLab project path" },
                    "branch":             { "type": "string", "description": "Release branch" },
                    "base_branch":        { "type": "string", "description": "Base branch, e.g. main" },
                    "release_version":    { "type": "string", "description": "Version label, e.g. v1.2.0" },
                    "commit_to_branch":   { "type": "boolean", "description": "Commit the release notes file to the branch", "default": false },
                    "release_notes_path": { "type": "string",  "description": "File path for release notes", "default": "RELEASE_NOTES.md" }
                  },
                  "required": ["project_path", "branch", "base_branch"]
                }
                """);
    }

    @Override
    public String execute(JsonNode params) throws Exception {
        String projectPath  = getRequired(params, "project_path");
        String branch       = getRequired(params, "branch");
        String baseBranch   = getRequired(params, "base_branch");
        String version      = getOptional(params, "release_version", branch);
        boolean commitToRepo = getOptionalBool(params, "commit_to_branch", false);
        String notesPath    = getOptional(params, "release_notes_path", "RELEASE_NOTES.md");

        JsonNode compare = client.compare(projectPath, baseBranch, branch);
        String content   = formatReleaseNotes(version, compare.path("commits"));

        if (commitToRepo) {
            ArrayNode actions = MAPPER.createArrayNode();
            ObjectNode action = actions.addObject();
            action.put("action", "create");
            action.put("file_path", notesPath);
            action.put("content", content);
            JsonNode commit = client.createCommit(
                    projectPath, branch, "chore: add release notes for " + version, actions);
            String sha = commit.path("id").asText();
            String url = commit.path("web_url").asText();
            return content + "\n---\n*Committed as `" + sha + "` — " + url + "*\n";
        }

        return content;
    }

    static String formatReleaseNotes(String version, JsonNode commits) {
        var sb = new StringBuilder();
        sb.append("# Release Notes — ").append(version).append("\n\n");

        if (!commits.isArray() || commits.isEmpty()) {
            sb.append("*No changes found since branching from base.*\n");
            return sb.toString();
        }

        Set<String> authors = new LinkedHashSet<>();
        String earliest = "", latest = "";

        sb.append("## Changes\n\n");
        for (JsonNode c : commits) {
            String sha    = c.path("short_id").asText("?");
            String title  = c.path("title").asText("(no message)");
            String author = c.path("author_name").asText("");
            String date   = shortDate(c.path("authored_date").asText(""));
            sb.append("- `").append(sha).append("` ").append(title)
              .append(" *(").append(author).append(", ").append(date).append(")*\n");
            authors.add(author);
            if (earliest.isEmpty() || date.compareTo(earliest) < 0) earliest = date;
            if (latest.isEmpty()   || date.compareTo(latest)   > 0) latest   = date;
        }

        sb.append("\n## Summary\n\n");
        sb.append("| | |\n|---|---|\n");
        sb.append("| Version | ").append(version).append(" |\n");
        sb.append("| Commits | ").append(commits.size()).append(" |\n");
        sb.append("| Authors | ").append(String.join(", ", authors)).append(" |\n");
        sb.append("| Date range | ").append(earliest).append(" → ").append(latest).append(" |\n");

        return sb.toString();
    }

    private static String shortDate(String iso) {
        return iso.length() > 10 ? iso.substring(0, 10) : iso;
    }
}
