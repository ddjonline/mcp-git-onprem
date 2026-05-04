package com.onprem.mcp.git.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public abstract class AbstractTool implements McpTool {

    protected static final ObjectMapper MAPPER = new ObjectMapper();

    protected static JsonNode schema(String json) {
        try {
            return MAPPER.readTree(json);
        } catch (Exception e) {
            throw new IllegalStateException("Invalid schema JSON: " + e.getMessage(), e);
        }
    }

    protected static String getRequired(JsonNode params, String field) {
        JsonNode node = params == null ? null : params.get(field);
        if (node == null || node.isNull()) {
            throw new IllegalArgumentException("Required parameter '" + field + "' is missing");
        }
        return node.asText();
    }

    protected static String getOptional(JsonNode params, String field, String defaultValue) {
        JsonNode node = params == null ? null : params.get(field);
        return (node != null && !node.isNull()) ? node.asText() : defaultValue;
    }

    protected static boolean getOptionalBool(JsonNode params, String field, boolean defaultValue) {
        JsonNode node = params == null ? null : params.get(field);
        return (node != null && !node.isNull()) ? node.asBoolean() : defaultValue;
    }
}
