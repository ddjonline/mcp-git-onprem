package com.onprem.mcp.git.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.onprem.mcp.git.gitlab.GitLabClient;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class CommitChangesTool extends AbstractTool {

    private final GitLabClient client;

    public CommitChangesTool(GitLabClient client) {
        this.client = client;
    }

    @Override
    public String getName() { return "commit_changes"; }

    @Override
    public String getDescription() {
        return "Commit one or more file actions (create, update, delete, move) to a branch. " +
               "A summary of all changes is appended to the commit description automatically.";
    }

    @Override
    public JsonNode getInputSchema() {
        return schema("""
                {
                  "type": "object",
                  "properties": {
                    "project_path":   { "type": "string", "description": "GitLab project path" },
                    "branch":         { "type": "string", "description": "Target branch" },
                    "commit_message": { "type": "string", "description": "Commit title" },
                    "actions": {
                      "type": "array",
                      "items": {
                        "type": "object",
                        "properties": {
                          "action":        { "type": "string", "enum": ["create","update","delete","move"] },
                          "file_path":     { "type": "string" },
                          "content":       { "type": "string" },
                          "previous_path": { "type": "string" }
                        },
                        "required": ["action", "file_path"]
                      }
                    }
                  },
                  "required": ["project_path", "branch", "commit_message", "actions"]
                }
                """);
    }

    @Override
    public String execute(JsonNode params) throws Exception {
        String projectPath   = getRequired(params, "project_path");
        String branch        = getRequired(params, "branch");
        String commitMessage = getRequired(params, "commit_message");
        JsonNode actions     = params.get("actions");

        if (actions == null || !actions.isArray() || actions.isEmpty()) {
            throw new IllegalArgumentException("'actions' must be a non-empty array");
        }

        String fullMessage = commitMessage + "\n\n" + buildCommitDescription(actions);
        JsonNode commit    = client.createCommit(projectPath, branch, fullMessage, actions);
        return formatCommit(commit);
    }

    static String buildCommitDescription(JsonNode actions) {
        Map<String, List<String>> byAction = new LinkedHashMap<>();
        byAction.put("create", new ArrayList<>());
        byAction.put("update", new ArrayList<>());
        byAction.put("delete", new ArrayList<>());
        byAction.put("move",   new ArrayList<>());

        for (JsonNode a : actions) {
            String action = a.path("action").asText("update");
            String path   = a.path("file_path").asText("");
            byAction.computeIfAbsent(action, k -> new ArrayList<>()).add(path);
        }

        List<String> parts = new ArrayList<>();
        addPart(parts, byAction.get("create"), "created");
        addPart(parts, byAction.get("update"), "updated");
        addPart(parts, byAction.get("delete"), "deleted");
        addPart(parts, byAction.get("move"),   "moved");
        return String.join("; ", parts);
    }

    private static void addPart(List<String> parts, List<String> files, String label) {
        if (files == null || files.isEmpty()) return;
        String noun = files.size() == 1 ? "1 file" : files.size() + " files";
        parts.add(noun + " " + label + " — " + String.join(", ", files));
    }

    private static String formatCommit(JsonNode commit) {
        String sha   = commit.path("id").asText();
        String title = commit.path("title").asText();
        String url   = commit.path("web_url").asText();
        return """
                # Commit Created

                **SHA:** `%s`
                **Title:** %s
                **URL:** %s
                """.formatted(sha, title, url);
    }
}
