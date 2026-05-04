package com.onprem.mcp.git.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.onprem.mcp.git.config.GitLabConfig;
import com.onprem.mcp.git.local.LocalGitService;

import java.nio.file.Path;

public class CheckoutRepositoryTool extends AbstractTool {

    private final LocalGitService localGit;
    private final GitLabConfig config;

    public CheckoutRepositoryTool(LocalGitService localGit, GitLabConfig config) {
        this.localGit = localGit;
        this.config = config;
    }

    @Override
    public String getName() { return "checkout_repository"; }

    @Override
    public String getDescription() {
        return "Clone or checkout a GitLab repository branch to a local directory. " +
               "Performs a fetch and checkout if the directory already contains a git repo.";
    }

    @Override
    public JsonNode getInputSchema() {
        return schema("""
                {
                  "type": "object",
                  "properties": {
                    "project_path":     { "type": "string", "description": "GitLab project path, e.g. 'group/project-name'" },
                    "branch":           { "type": "string", "description": "Branch name to checkout" },
                    "target_directory": { "type": "string", "description": "Local path to checkout into. Defaults to GIT_CHECKOUT_DIR/<project-name>" }
                  },
                  "required": ["project_path", "branch"]
                }
                """);
    }

    @Override
    public String execute(JsonNode params) throws Exception {
        String projectPath = getRequired(params, "project_path");
        String branch      = getRequired(params, "branch");
        String targetDir   = getOptional(params, "target_directory", defaultDir(projectPath));
        return localGit.checkout(projectPath, branch, targetDir);
    }

    private String defaultDir(String projectPath) {
        String name = projectPath.contains("/")
                ? projectPath.substring(projectPath.lastIndexOf('/') + 1)
                : projectPath;
        return Path.of(config.defaultCheckoutBase(), name).toString();
    }
}
