package com.onprem.mcp.git.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class CommitChangesToolTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static ArrayNode actions(String... specs) throws Exception {
        ArrayNode arr = MAPPER.createArrayNode();
        for (String spec : specs) {
            String[] parts = spec.split(":", 2);
            arr.addObject().put("action", parts[0]).put("file_path", parts[1]);
        }
        return arr;
    }

    @Test
    void singleCreateAction() throws Exception {
        String desc = CommitChangesTool.buildCommitDescription(actions("create:src/Foo.java"));
        assertThat(desc).isEqualTo("1 file created — src/Foo.java");
    }

    @Test
    void singleUpdateAction() throws Exception {
        String desc = CommitChangesTool.buildCommitDescription(actions("update:src/Bar.java"));
        assertThat(desc).isEqualTo("1 file updated — src/Bar.java");
    }

    @Test
    void singleDeleteAction() throws Exception {
        String desc = CommitChangesTool.buildCommitDescription(actions("delete:src/Old.java"));
        assertThat(desc).isEqualTo("1 file deleted — src/Old.java");
    }

    @Test
    void singleMoveAction() throws Exception {
        String desc = CommitChangesTool.buildCommitDescription(actions("move:src/New.java"));
        assertThat(desc).isEqualTo("1 file moved — src/New.java");
    }

    @Test
    void multipleFilesOfSameTypeShowsCount() throws Exception {
        String desc = CommitChangesTool.buildCommitDescription(
                actions("create:a.java", "create:b.java", "create:c.java"));
        assertThat(desc).isEqualTo("3 files created — a.java, b.java, c.java");
    }

    @Test
    void mixedActionsProduceSemicolonSeparatedParts() throws Exception {
        String desc = CommitChangesTool.buildCommitDescription(
                actions("create:new.java", "update:changed.java", "delete:old.java"));
        assertThat(desc)
                .contains("1 file created — new.java")
                .contains("1 file updated — changed.java")
                .contains("1 file deleted — old.java");
        // parts are semicolon-separated
        assertThat(desc.split(";")).hasSize(3);
    }

    @Test
    void emptyActionsReturnsEmptyString() {
        ArrayNode empty = MAPPER.createArrayNode();
        String desc = CommitChangesTool.buildCommitDescription(empty);
        assertThat(desc).isEmpty();
    }

    @Test
    void unknownActionTypeIsHandled() throws Exception {
        // unknown action types still go into the result via computeIfAbsent
        ArrayNode arr = MAPPER.createArrayNode();
        arr.addObject().put("action", "chmod").put("file_path", "script.sh");
        // should not throw
        assertThatCode(() -> CommitChangesTool.buildCommitDescription(arr))
                .doesNotThrowAnyException();
    }
}
