package com.onprem.mcp.git.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class CompareBranchesDetailedToolTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static ObjectNode compareResponse(int commits, int diffs) {
        ObjectNode root = MAPPER.createObjectNode();
        ArrayNode commitsArr = root.putArray("commits");
        for (int i = 0; i < commits; i++) {
            commitsArr.addObject()
                    .put("short_id", "abc%d".formatted(i))
                    .put("title", "Commit message %d".formatted(i))
                    .put("author_name", "Author %d".formatted(i))
                    .put("authored_date", "2024-03-01T10:00:00Z");
        }
        ArrayNode diffsArr = root.putArray("diffs");
        for (int i = 0; i < diffs; i++) {
            diffsArr.addObject()
                    .put("old_path", "src/File%d.java".formatted(i))
                    .put("new_path", "src/File%d.java".formatted(i))
                    .put("new_file", false)
                    .put("deleted_file", false)
                    .put("renamed_file", false)
                    .put("diff", "@@ -1 +1 @@\n-old line\n+new line");
        }
        return root;
    }

    @Test
    void emptyCommitsAndDiffs_showsNoCommitsMessage() {
        String result = CompareBranchesDetailedTool.formatDetailedComparison(
                "group/repo", "feature", "main", compareResponse(0, 0));
        assertThat(result).contains("No commits found between branches");
    }

    @Test
    void commitsAreListedWithShortIdTitleAndAuthor() {
        String result = CompareBranchesDetailedTool.formatDetailedComparison(
                "group/repo", "feature", "main", compareResponse(2, 0));
        assertThat(result).contains("abc0", "Commit message 0", "Author 0");
        assertThat(result).contains("abc1", "Commit message 1", "Author 1");
    }

    @Test
    void dateIsTruncatedToYyyyMmDd() {
        String result = CompareBranchesDetailedTool.formatDetailedComparison(
                "group/repo", "feature", "main", compareResponse(1, 0));
        assertThat(result).contains("2024-03-01");
        assertThat(result).doesNotContain("T10:00:00Z");
    }

    @Test
    void diffBlockIsWrappedInFencedCodeBlock() {
        String result = CompareBranchesDetailedTool.formatDetailedComparison(
                "group/repo", "feature", "main", compareResponse(0, 1));
        assertThat(result).contains("```diff");
        assertThat(result).contains("+new line");
    }

    @Test
    void newFileShowsPlusPrefix() {
        ObjectNode root = MAPPER.createObjectNode();
        root.putArray("commits");
        root.putArray("diffs").addObject()
                .put("old_path", "")
                .put("new_path", "src/New.java")
                .put("new_file", true)
                .put("deleted_file", false)
                .put("renamed_file", false)
                .put("diff", "");
        String result = CompareBranchesDetailedTool.formatDetailedComparison(
                "g/r", "f", "m", root);
        assertThat(result).contains("### + src/New.java").contains("new file");
    }

    @Test
    void deletedFileShowsMinusPrefix() {
        ObjectNode root = MAPPER.createObjectNode();
        root.putArray("commits");
        root.putArray("diffs").addObject()
                .put("old_path", "src/Old.java")
                .put("new_path", "")
                .put("new_file", false)
                .put("deleted_file", true)
                .put("renamed_file", false)
                .put("diff", "");
        String result = CompareBranchesDetailedTool.formatDetailedComparison(
                "g/r", "f", "m", root);
        assertThat(result).contains("### - src/Old.java").contains("deleted");
    }

    @Test
    void renamedFileShowsArrowAndBothPaths() {
        ObjectNode root = MAPPER.createObjectNode();
        root.putArray("commits");
        root.putArray("diffs").addObject()
                .put("old_path", "src/OldName.java")
                .put("new_path", "src/NewName.java")
                .put("new_file", false)
                .put("deleted_file", false)
                .put("renamed_file", true)
                .put("diff", "");
        String result = CompareBranchesDetailedTool.formatDetailedComparison(
                "g/r", "f", "m", root);
        assertThat(result).contains("OldName.java").contains("NewName.java").contains("renamed");
    }

    @Test
    void headerContainsProjectSourceAndTarget() {
        String result = CompareBranchesDetailedTool.formatDetailedComparison(
                "my-group/my-repo", "feature/x", "main", compareResponse(0, 0));
        assertThat(result).contains("my-group/my-repo");
        assertThat(result).contains("feature/x");
        assertThat(result).contains("main");
    }
}
