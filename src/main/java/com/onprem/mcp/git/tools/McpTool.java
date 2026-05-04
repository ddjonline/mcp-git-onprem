package com.onprem.mcp.git.tools;

import com.fasterxml.jackson.databind.JsonNode;

public interface McpTool {
    String getName();
    String getDescription();
    JsonNode getInputSchema();
    String execute(JsonNode params) throws Exception;
}
