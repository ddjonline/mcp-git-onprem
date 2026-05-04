package com.onprem.mcp.git.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class AbstractToolTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    // Minimal concrete subclass used only to access protected static methods
    private static final AbstractTool TOOL = new AbstractTool() {
        @Override public String getName() { return "test"; }
        @Override public String getDescription() { return ""; }
        @Override public JsonNode getInputSchema() { return MAPPER.createObjectNode(); }
        @Override public String execute(JsonNode params) { return ""; }
    };

    @Test
    void getRequired_returnsValueWhenPresent() {
        ObjectNode params = MAPPER.createObjectNode().put("key", "value");
        assertThat(AbstractTool.getRequired(params, "key")).isEqualTo("value");
    }

    @Test
    void getRequired_throwsWhenFieldMissing() {
        ObjectNode params = MAPPER.createObjectNode();
        assertThatThrownBy(() -> AbstractTool.getRequired(params, "missing"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("missing");
    }

    @Test
    void getRequired_throwsWhenFieldIsJsonNull() throws Exception {
        JsonNode params = MAPPER.readTree("{\"key\": null}");
        assertThatThrownBy(() -> AbstractTool.getRequired(params, "key"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void getRequired_throwsWhenParamsIsNull() {
        assertThatThrownBy(() -> AbstractTool.getRequired(null, "key"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void getOptional_returnsValueWhenPresent() {
        ObjectNode params = MAPPER.createObjectNode().put("key", "hello");
        assertThat(AbstractTool.getOptional(params, "key", "default")).isEqualTo("hello");
    }

    @Test
    void getOptional_returnsDefaultWhenMissing() {
        ObjectNode params = MAPPER.createObjectNode();
        assertThat(AbstractTool.getOptional(params, "missing", "default")).isEqualTo("default");
    }

    @Test
    void getOptional_returnsDefaultWhenNull() throws Exception {
        JsonNode params = MAPPER.readTree("{\"key\": null}");
        assertThat(AbstractTool.getOptional(params, "key", "default")).isEqualTo("default");
    }

    @Test
    void getOptional_returnsDefaultWhenParamsIsNull() {
        assertThat(AbstractTool.getOptional(null, "key", "fallback")).isEqualTo("fallback");
    }

    @Test
    void getOptionalBool_returnsTrueWhenPresent() throws Exception {
        JsonNode params = MAPPER.readTree("{\"flag\": true}");
        assertThat(AbstractTool.getOptionalBool(params, "flag", false)).isTrue();
    }

    @Test
    void getOptionalBool_returnsDefaultWhenMissing() {
        ObjectNode params = MAPPER.createObjectNode();
        assertThat(AbstractTool.getOptionalBool(params, "flag", true)).isTrue();
    }
}
