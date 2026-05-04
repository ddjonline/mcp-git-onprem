package com.onprem.mcp.git.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.onprem.mcp.git.gitlab.GitLabClient;

public class CreateBranchTool extends AbstractTool {

    private final GitLabClient client;

    public CreateBranchTool(GitLabClient client) {
        this.client = client;
    }

    @Override
    public String getName() { return "create_branch"; }

    @Override
    public String getDescription() {
        return "Create a new branch in a GitLab repository from a given ref (branch, tag, or commit SHA).";
    }

    @Override
    public JsonNode getInputSchema() {
        return schema("""
                {
                  "type": "object",
                  "properties": {
                    "project_path": { "type": "string", "description": "GitLab project path" },
                    "branch_name":  { "type": "string", "description": "Name of the new branch" },
                    "ref":          { "type": "string", "description": "Branch, tag, or SHA to branch from" }
                  },
                  "required": ["project_path", "branch_name", "ref"]
                }
                """);
    }

    @Override
    public String execute(JsonNode params) throws Exception {
        String projectPath = getRequired(params, "project_path");
        String branchName  = getRequired(params, "branch_name");
        String ref         = getRequired(params, "ref");
        JsonNode branch    = client.createBranch(projectPath, branchName, ref);
        return formatBranch(projectPath, branch);
    }

    private static String formatBranch(String projectPath, JsonNode branch) {
        String name = branch.path("name").asText();
        String sha  = branch.path("commit").path("id").asText();
        String url  = branch.path("web_url").asText();
        return """
                # Branch Created

                **Project:** %s
                **Branch:** `%s`
                **Commit:** `%s`
                **URL:** %s
                """.formatted(projectPath, name, sha, url);
    }
}
