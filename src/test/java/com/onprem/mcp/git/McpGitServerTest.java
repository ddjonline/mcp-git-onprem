package com.onprem.mcp.git;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onprem.mcp.git.tools.McpTool;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

class McpGitServerTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static McpTool stubTool(String name, String result) {
        return new McpTool() {
            @Override public String getName()        { return name; }
            @Override public String getDescription() { return "stub " + name; }
            @Override public JsonNode getInputSchema() { return MAPPER.createObjectNode(); }
            @Override public String execute(JsonNode p) { return result; }
        };
    }

    private static McpTool failingTool(String name) {
        return new McpTool() {
            @Override public String getName()        { return name; }
            @Override public String getDescription() { return "failing"; }
            @Override public JsonNode getInputSchema() { return MAPPER.createObjectNode(); }
            @Override public String execute(JsonNode p) { throw new RuntimeException("boom"); }
        };
    }

    private JsonNode send(List<McpTool> tools, String requestJson) throws Exception {
        StringWriter sw = new StringWriter();
        McpGitServer.run(tools, new BufferedReader(new StringReader(requestJson + "\n")), new PrintWriter(sw, true));
        String output = sw.toString().strip();
        assertThat(output).isNotEmpty();
        return MAPPER.readTree(output);
    }

    @Test
    void initialize_returnsProtocolVersionAndServerInfo() throws Exception {
        JsonNode resp = send(List.of(), """
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}""");
        assertThat(resp.path("result").path("protocolVersion").asText()).isEqualTo("2024-11-05");
        assertThat(resp.path("result").path("serverInfo").path("name").asText()).isEqualTo("mcp-git-onprem");
    }

    @Test
    void toolsList_containsAllRegisteredTools() throws Exception {
        List<McpTool> tools = List.of(stubTool("tool_a", ""), stubTool("tool_b", ""));
        JsonNode resp = send(tools, """
                {"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}""");
        JsonNode toolsArr = resp.path("result").path("tools");
        assertThat(toolsArr.isArray()).isTrue();
        assertThat(toolsArr).hasSize(2);
        assertThat(toolsArr.get(0).path("name").asText()).isEqualTo("tool_a");
        assertThat(toolsArr.get(1).path("name").asText()).isEqualTo("tool_b");
    }

    @Test
    void toolsCall_returnsToolOutputInContentText() throws Exception {
        List<McpTool> tools = List.of(stubTool("my_tool", "hello world"));
        JsonNode resp = send(tools, """
                {"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"my_tool","arguments":{}}}""");
        JsonNode text = resp.path("result").path("content").get(0).path("text");
        assertThat(text.asText()).isEqualTo("hello world");
    }

    @Test
    void toolsCall_unknownTool_setsIsErrorTrue() throws Exception {
        JsonNode resp = send(List.of(), """
                {"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"no_such_tool","arguments":{}}}""");
        // The dispatcher throws McpError for unknown tool → error field set
        assertThat(resp.has("error")).isTrue();
        assertThat(resp.path("error").path("code").asInt()).isEqualTo(-32601);
    }

    @Test
    void toolsCall_toolThrows_setsIsErrorInResult() throws Exception {
        List<McpTool> tools = List.of(failingTool("bad_tool"));
        JsonNode resp = send(tools, """
                {"jsonrpc":"2.0","id":5,"method":"tools/call","params":{"name":"bad_tool","arguments":{}}}""");
        assertThat(resp.path("result").path("isError").asBoolean()).isTrue();
        assertThat(resp.path("result").path("content").get(0).path("text").asText())
                .contains("boom");
    }

    @Test
    void notification_producesNoOutput() throws Exception {
        StringWriter sw = new StringWriter();
        McpGitServer.run(
                List.of(),
                new BufferedReader(new StringReader("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}\n")),
                new PrintWriter(sw, true));
        assertThat(sw.toString().strip()).isEmpty();
    }

    @Test
    void ping_returnsEmptyResult() throws Exception {
        JsonNode resp = send(List.of(), """
                {"jsonrpc":"2.0","id":6,"method":"ping","params":{}}""");
        assertThat(resp.path("result").isEmpty()).isTrue();
    }

    @Test
    void invalidJson_returnsParseError() throws Exception {
        JsonNode resp = send(List.of(), "not-valid-json");
        assertThat(resp.has("error")).isTrue();
        assertThat(resp.path("error").path("code").asInt()).isEqualTo(-32700);
    }

    @Test
    void unknownMethod_returnsMethodNotFound() throws Exception {
        JsonNode resp = send(List.of(), """
                {"jsonrpc":"2.0","id":7,"method":"foo/bar","params":{}}""");
        assertThat(resp.path("error").path("code").asInt()).isEqualTo(-32601);
    }

    @Test
    void responsePreservesRequestId() throws Exception {
        JsonNode resp = send(List.of(), """
                {"jsonrpc":"2.0","id":42,"method":"ping","params":{}}""");
        assertThat(resp.path("id").asInt()).isEqualTo(42);
    }
}
