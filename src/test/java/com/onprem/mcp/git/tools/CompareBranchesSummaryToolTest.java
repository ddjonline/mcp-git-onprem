package com.onprem.mcp.git.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class CompareBranchesSummaryToolTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void emptyComparison_showsIdenticalBranchesMessage() {
        ObjectNode root = MAPPER.createObjectNode();
        root.putArray("commits");
        root.putArray("diffs");
        String result = CompareBranchesSummaryTool.formatSummary("g/r", "f", "m", root);
        assertThat(result).contains("No commits found");
    }

    @Test
    void commitCountAppearsInSummaryTable() {
        ObjectNode root = buildResponse(3, 2);
        String result = CompareBranchesSummaryTool.formatSummary("g/r", "f", "m", root);
        assertThat(result).contains("| Commits | 3 |");
    }

    @Test
    void fileCountAppearsInSummaryTable() {
        ObjectNode root = buildResponse(1, 4);
        String result = CompareBranchesSummaryTool.formatSummary("g/r", "f", "m", root);
        assertThat(result).contains("| Files changed | 4 |");
    }

    @Test
    void filesChangedTableListsEachFile() {
        ObjectNode root = buildResponse(1, 2);
        String result = CompareBranchesSummaryTool.formatSummary("g/r", "f", "m", root);
        assertThat(result).contains("src/File0.java");
        assertThat(result).contains("src/File1.java");
    }

    @Test
    void countDiffLines_correctlyCounts() {
        String diff = "@@ -1,3 +1,4 @@\n context\n-removed\n+added1\n+added2\n context";
        int[] counts = CompareBranchesSummaryTool.countDiffLines(diff);
        assertThat(counts[0]).isEqualTo(2); // added
        assertThat(counts[1]).isEqualTo(1); // removed
    }

    @Test
    void countDiffLines_ignoresHunkHeaders() {
        String diff = "--- a/file\n+++ b/file\n@@ -1 +1 @@\n-old\n+new";
        int[] counts = CompareBranchesSummaryTool.countDiffLines(diff);
        assertThat(counts[0]).isEqualTo(1);
        assertThat(counts[1]).isEqualTo(1);
    }

    @Test
    void countDiffLines_emptyDiffReturnsZeros() {
        int[] counts = CompareBranchesSummaryTool.countDiffLines("");
        assertThat(counts[0]).isZero();
        assertThat(counts[1]).isZero();
    }

    @Test
    void headerContainsProjectAndBranchNames() {
        ObjectNode root = buildResponse(1, 1);
        String result = CompareBranchesSummaryTool.formatSummary("my/proj", "feat", "main", root);
        assertThat(result).contains("my/proj", "feat", "main");
    }

    private static ObjectNode buildResponse(int commits, int diffs) {
        ObjectNode root = MAPPER.createObjectNode();
        ArrayNode commitsArr = root.putArray("commits");
        for (int i = 0; i < commits; i++) commitsArr.addObject().put("title", "c" + i);
        ArrayNode diffsArr = root.putArray("diffs");
        for (int i = 0; i < diffs; i++) {
            diffsArr.addObject()
                    .put("old_path", "src/File%d.java".formatted(i))
                    .put("new_path", "src/File%d.java".formatted(i))
                    .put("new_file", false)
                    .put("deleted_file", false)
                    .put("renamed_file", false)
                    .put("diff", "+added line\n-removed line");
        }
        return root;
    }
}
