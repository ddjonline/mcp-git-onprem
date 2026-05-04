package com.onprem.mcp.git.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class CreateReleaseNotesToolTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static ArrayNode commits(int count) {
        ArrayNode arr = MAPPER.createArrayNode();
        for (int i = 0; i < count; i++) {
            arr.addObject()
                    .put("short_id", "sha%d".formatted(i))
                    .put("title", "Fix issue %d".formatted(i))
                    .put("author_name", "Dev %d".formatted(i % 2))
                    .put("authored_date", "2024-0%d-01T00:00:00Z".formatted(i + 1));
        }
        return arr;
    }

    @Test
    void emptyCommits_showsNoChangesMessage() {
        String result = CreateReleaseNotesTool.formatReleaseNotes("v1.0.0", MAPPER.createArrayNode());
        assertThat(result).contains("No changes found");
    }

    @Test
    void versionAppearsInHeader() {
        String result = CreateReleaseNotesTool.formatReleaseNotes("v2.3.1", commits(1));
        assertThat(result).contains("v2.3.1");
    }

    @Test
    void eachCommitTitleAppearsInOutput() {
        String result = CreateReleaseNotesTool.formatReleaseNotes("v1.0", commits(3));
        assertThat(result).contains("Fix issue 0", "Fix issue 1", "Fix issue 2");
    }

    @Test
    void eachCommitShaAppearsInOutput() {
        String result = CreateReleaseNotesTool.formatReleaseNotes("v1.0", commits(2));
        assertThat(result).contains("sha0", "sha1");
    }

    @Test
    void allAuthorsListedInSummary() {
        String result = CreateReleaseNotesTool.formatReleaseNotes("v1.0", commits(3));
        assertThat(result).contains("Dev 0").contains("Dev 1");
    }

    @Test
    void commitCountAppearsInSummaryTable() {
        String result = CreateReleaseNotesTool.formatReleaseNotes("v1.0", commits(5));
        assertThat(result).contains("| Commits | 5 |");
    }

    @Test
    void dateRangeAppearsInSummaryTable() {
        String result = CreateReleaseNotesTool.formatReleaseNotes("v1.0", commits(3));
        // commits have dates 2024-01-01, 2024-02-01, 2024-03-01
        assertThat(result).contains("2024-01-01").contains("2024-03-01");
    }

    @Test
    void duplicateAuthorsDeduplicatedInSummary() {
        // commits(4) uses author "Dev 0" and "Dev 1" alternating — each appears once
        String result = CreateReleaseNotesTool.formatReleaseNotes("v1.0", commits(4));
        long devZeroCount = result.lines()
                .filter(l -> l.contains("| Authors |"))
                .mapToLong(l -> l.chars().filter(c -> c == '0').count())
                .sum();
        // "Dev 0" should appear only once in the authors cell
        assertThat(result).containsOnlyOnce("Dev 0, Dev 1");
    }
}
