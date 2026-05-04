package com.onprem.mcp.git;

import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.onprem.mcp.git.config.GitLabConfig;
import com.onprem.mcp.git.gitlab.GitLabClient;
import com.onprem.mcp.git.local.LocalGitService;
import com.onprem.mcp.git.tools.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public class McpGitServer {

    private static final Logger log = LoggerFactory.getLogger(McpGitServer.class);
    static final ObjectMapper MAPPER = new ObjectMapper();

    public static void main(String[] args) throws Exception {
        GitLabConfig config   = GitLabConfig.fromEnvironment();
        GitLabClient client   = new GitLabClient(config, MAPPER);
        LocalGitService local = new LocalGitService(config);

        List<McpTool> tools = List.of(
                new CheckoutRepositoryTool(local, config),
                new CompareBranchesDetailedTool(client),
                new CompareBranchesSummaryTool(client),
                new CreateBranchTool(client),
                new CommitChangesTool(client),
                new CreateReleaseNotesTool(client)
        );

        run(tools, new BufferedReader(new InputStreamReader(System.in)), new PrintWriter(System.out, true));
    }

    static void run(List<McpTool> tools, BufferedReader in, PrintWriter out) throws Exception {
        Map<String, McpTool> byName = tools.stream()
                .collect(Collectors.toMap(McpTool::getName, Function.identity()));

        log.info("MCP Git On-Prem Server ready ({} tools registered)", tools.size());

        String line;
        while ((line = in.readLine()) != null) {
            line = line.strip();
            if (line.isEmpty()) continue;

            ObjectNode response = MAPPER.createObjectNode().put("jsonrpc", "2.0");
            try {
                JsonNode req    = MAPPER.readTree(line);
                JsonNode id     = req.get("id");
                if (id != null) response.set("id", id);
                String method   = req.path("method").asText();

                if (method.startsWith("notifications/")) continue;

                JsonNode result = switch (method) {
                    case "initialize"  -> handleInitialize();
                    case "tools/list"  -> handleToolsList(tools);
                    case "tools/call"  -> handleToolCall(req.get("params"), byName);
                    case "ping"        -> MAPPER.createObjectNode();
                    default            -> throw new McpError(-32601, "Method not found: " + method);
                };
                response.set("result", result);

            } catch (McpError e) {
                response.set("error", MAPPER.createObjectNode()
                        .put("code", e.code).put("message", e.getMessage()));
            } catch (JsonParseException e) {
                response.set("error", MAPPER.createObjectNode()
                        .put("code", -32700).put("message", "Parse error: " + e.getOriginalMessage()));
            } catch (Exception e) {
                log.error("Unhandled error processing request", e);
                response.set("error", MAPPER.createObjectNode()
                        .put("code", -32603).put("message", "Internal error: " + e.getMessage()));
            }

            out.println(MAPPER.writeValueAsString(response));
        }

        log.info("Server stopped.");
    }

    private static JsonNode handleInitialize() {
        ObjectNode result = MAPPER.createObjectNode();
        result.put("protocolVersion", "2024-11-05");
        result.putObject("serverInfo").put("name", "mcp-git-onprem").put("version", "1.0.0");
        result.putObject("capabilities").putObject("tools");
        return result;
    }

    private static JsonNode handleToolsList(List<McpTool> tools) {
        ArrayNode arr = MAPPER.createArrayNode();
        tools.forEach(t -> {
            ObjectNode node = arr.addObject();
            node.put("name", t.getName());
            node.put("description", t.getDescription());
            node.set("inputSchema", t.getInputSchema());
        });
        return MAPPER.createObjectNode().set("tools", arr);
    }

    private static JsonNode handleToolCall(JsonNode params, Map<String, McpTool> tools) throws Exception {
        String name   = params == null ? "" : params.path("name").asText();
        JsonNode args = params == null ? MAPPER.createObjectNode() : params.path("arguments");

        McpTool tool = tools.get(name);
        if (tool == null) throw new McpError(-32601, "Tool not found: " + name);

        ObjectNode result  = MAPPER.createObjectNode();
        ArrayNode  content = result.putArray("content");
        ObjectNode text    = content.addObject().put("type", "text");

        try {
            text.put("text", tool.execute(args));
        } catch (Exception e) {
            log.error("Tool '{}' failed", name, e);
            result.put("isError", true);
            text.put("text", "Error: " + e.getMessage());
        }

        return result;
    }

    static class McpError extends Exception {
        final int code;
        McpError(int code, String message) { super(message); this.code = code; }
    }
}
