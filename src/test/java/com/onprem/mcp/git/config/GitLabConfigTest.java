package com.onprem.mcp.git.config;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

class GitLabConfigTest {

    @Test
    void loadsAllFieldsFromEnv() {
        var config = GitLabConfig.from(Map.of(
                "GITLAB_URL", "https://gitlab.corp.com",
                "GITLAB_TOKEN", "glpat-abc123",
                "GIT_CHECKOUT_DIR", "/tmp/checkouts"
        ));
        assertThat(config.gitLabUrl()).isEqualTo("https://gitlab.corp.com");
        assertThat(config.accessToken()).isEqualTo("glpat-abc123");
        assertThat(config.defaultCheckoutBase()).isEqualTo("/tmp/checkouts");
    }

    @Test
    void stripsTrailingSlashFromUrl() {
        var config = GitLabConfig.from(Map.of(
                "GITLAB_URL", "https://gitlab.corp.com///",
                "GITLAB_TOKEN", "tok"
        ));
        assertThat(config.gitLabUrl()).isEqualTo("https://gitlab.corp.com");
    }

    @Test
    void defaultsCheckoutDirToHomeWhenAbsent() {
        var config = GitLabConfig.from(Map.of(
                "GITLAB_URL", "https://gitlab.corp.com",
                "GITLAB_TOKEN", "tok"
        ));
        assertThat(config.defaultCheckoutBase()).contains("git-checkouts");
    }

    @Test
    void throwsWhenGitlabUrlMissing() {
        assertThatThrownBy(() -> GitLabConfig.from(Map.of("GITLAB_TOKEN", "tok")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GITLAB_URL");
    }

    @Test
    void throwsWhenGitlabUrlBlank() {
        assertThatThrownBy(() -> GitLabConfig.from(Map.of("GITLAB_URL", "  ", "GITLAB_TOKEN", "tok")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GITLAB_URL");
    }

    @Test
    void throwsWhenTokenMissing() {
        assertThatThrownBy(() -> GitLabConfig.from(Map.of("GITLAB_URL", "https://gitlab.corp.com")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GITLAB_TOKEN");
    }

    @Test
    void throwsWhenTokenBlank() {
        Map<String, String> env = new HashMap<>();
        env.put("GITLAB_URL", "https://gitlab.corp.com");
        env.put("GITLAB_TOKEN", "");
        assertThatThrownBy(() -> GitLabConfig.from(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GITLAB_TOKEN");
    }
}
