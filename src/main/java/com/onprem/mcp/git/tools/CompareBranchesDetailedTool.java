package com.onprem.mcp.git.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.onprem.mcp.git.gitlab.GitLabClient;

public class CompareBranchesDetailedTool extends AbstractTool {

    private final GitLabClient client;

    public CompareBranchesDetailedTool(GitLabClient client) {
        this.client = client;
    }

    @Override
    public String getName() { return "compare_branches_detailed"; }

    @Override
    public String getDescription() {
        return "Compare two branches and return a detailed changelog: commit history, " +
               "changed files, and unified diffs.";
    }

    @Override
    public JsonNode getInputSchema() {
        return schema("""
                {
                  "type": "object",
                  "properties": {
                    "project_path":  { "type": "string", "description": "GitLab project path" },
                    "source_branch": { "type": "string", "description": "Branch with new changes" },
                    "target_branch": { "type": "string", "description": "Base branch to compare against" }
                  },
                  "required": ["project_path", "source_branch", "target_branch"]
                }
                """);
    }

    @Override
    public String execute(JsonNode params) throws Exception {
        String projectPath = getRequired(params, "project_path");
        String source      = getRequired(params, "source_branch");
        String target      = getRequired(params, "target_branch");
        JsonNode compare   = client.compare(projectPath, target, source);
        return formatDetailedComparison(projectPath, source, target, compare);
    }

    static String formatDetailedComparison(String projectPath, String source, String target, JsonNode compare) {
        var sb = new StringBuilder();
        sb.append("# Detailed Branch Comparison\n\n");
        sb.append("**Project:** ").append(projectPath).append("  \n");
        sb.append("**Source:** `").append(source).append("`  \n");
        sb.append("**Target:** `").append(target).append("`\n\n");

        JsonNode commits = compare.path("commits");
        if (commits.isArray() && !commits.isEmpty()) {
            sb.append("## Commits (").append(commits.size()).append(")\n\n");
            commits.forEach(c -> sb
                    .append("- **").append(c.path("short_id").asText("?")).append("** ")
                    .append(c.path("title").asText(""))
                    .append(" — ").append(c.path("author_name").asText(""))
                    .append(" (").append(shortDate(c.path("authored_date").asText(""))).append(")\n"));
            sb.append("\n");
        } else {
            sb.append("*No commits found between branches.*\n\n");
        }

        JsonNode diffs = compare.path("diffs");
        if (diffs.isArray() && !diffs.isEmpty()) {
            sb.append("## File Changes (").append(diffs.size()).append(" files)\n\n");
            diffs.forEach(d -> {
                String oldPath  = d.path("old_path").asText("");
                String newPath  = d.path("new_path").asText("");
                boolean isNew     = d.path("new_file").asBoolean(false);
                boolean isDeleted = d.path("deleted_file").asBoolean(false);
                boolean isRenamed = d.path("renamed_file").asBoolean(false);

                if (isNew)          sb.append("### + ").append(newPath).append(" *(new file)*\n");
                else if (isDeleted) sb.append("### - ").append(oldPath).append(" *(deleted)*\n");
                else if (isRenamed) sb.append("### → ").append(oldPath).append(" → ").append(newPath).append(" *(renamed)*\n");
                else                sb.append("### ~ ").append(newPath).append(" *(modified)*\n");

                String diff = d.path("diff").asText("");
                if (!diff.isBlank()) sb.append("```diff\n").append(diff).append("\n```\n");
                sb.append("\n");
            });
        } else {
            sb.append("*No file diffs available.*\n");
        }

        return sb.toString();
    }

    static String shortDate(String iso) {
        return iso.length() > 10 ? iso.substring(0, 10) : iso;
    }
}
