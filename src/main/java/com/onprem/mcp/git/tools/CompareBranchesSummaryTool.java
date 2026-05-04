package com.onprem.mcp.git.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.onprem.mcp.git.gitlab.GitLabClient;

public class CompareBranchesSummaryTool extends AbstractTool {

    private final GitLabClient client;

    public CompareBranchesSummaryTool(GitLabClient client) {
        this.client = client;
    }

    @Override
    public String getName() { return "compare_branches_summary"; }

    @Override
    public String getDescription() {
        return "Compare two branches and return a summary: commit count, files changed, " +
               "and per-file insertion/deletion statistics.";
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
        return formatSummary(projectPath, source, target, compare);
    }

    static String formatSummary(String projectPath, String source, String target, JsonNode compare) {
        var sb = new StringBuilder();
        sb.append("# Branch Comparison Summary\n\n");
        sb.append("**Project:** ").append(projectPath).append("  \n");
        sb.append("**Source:** `").append(source).append("`  \n");
        sb.append("**Target:** `").append(target).append("`\n\n");

        JsonNode commits = compare.path("commits");
        int commitCount  = commits.isArray() ? commits.size() : 0;

        if (commitCount == 0) {
            sb.append("*No commits found between branches — branches may be identical.*\n");
            return sb.toString();
        }

        JsonNode diffs = compare.path("diffs");
        int fileCount  = diffs.isArray() ? diffs.size() : 0;
        int[] totals   = totalLines(diffs);

        sb.append("## Summary\n\n");
        sb.append("| Metric | Count |\n|---|---|\n");
        sb.append("| Commits | ").append(commitCount).append(" |\n");
        sb.append("| Files changed | ").append(fileCount).append(" |\n");
        sb.append("| Lines added | +").append(totals[0]).append(" |\n");
        sb.append("| Lines deleted | -").append(totals[1]).append(" |\n\n");

        if (fileCount > 0) {
            sb.append("## Files Changed\n\n");
            sb.append("| File | Status | +Lines | -Lines |\n|---|---|---|---|\n");
            diffs.forEach(d -> {
                String path   = d.path("new_path").asText(d.path("old_path").asText(""));
                String status = fileStatus(d);
                int[] lc      = countDiffLines(d.path("diff").asText(""));
                sb.append("| ").append(path)
                  .append(" | ").append(status)
                  .append(" | +").append(lc[0])
                  .append(" | -").append(lc[1])
                  .append(" |\n");
            });
        }

        return sb.toString();
    }

    private static String fileStatus(JsonNode diff) {
        if (diff.path("new_file").asBoolean())     return "added";
        if (diff.path("deleted_file").asBoolean()) return "deleted";
        if (diff.path("renamed_file").asBoolean()) return "renamed";
        return "modified";
    }

    private static int[] totalLines(JsonNode diffs) {
        int added = 0, deleted = 0;
        if (diffs.isArray()) {
            for (JsonNode d : diffs) {
                int[] lc = countDiffLines(d.path("diff").asText(""));
                added   += lc[0];
                deleted += lc[1];
            }
        }
        return new int[]{added, deleted};
    }

    static int[] countDiffLines(String diff) {
        int added = 0, deleted = 0;
        for (String line : diff.split("\n", -1)) {
            if (line.startsWith("+") && !line.startsWith("+++")) added++;
            else if (line.startsWith("-") && !line.startsWith("---")) deleted++;
        }
        return new int[]{added, deleted};
    }
}
