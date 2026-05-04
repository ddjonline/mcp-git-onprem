package com.onprem.mcp.git.config;

import java.nio.file.Path;
import java.util.Map;

public record GitLabConfig(String gitLabUrl, String accessToken, String defaultCheckoutBase) {

    public static GitLabConfig fromEnvironment() {
        return from(System.getenv());
    }

    static GitLabConfig from(Map<String, String> env) {
        String url = require(env, "GITLAB_URL").stripTrailing().replaceAll("/+$", "");
        String token = require(env, "GITLAB_TOKEN");
        String base = env.getOrDefault("GIT_CHECKOUT_DIR", "").strip();
        if (base.isEmpty()) {
            base = Path.of(System.getProperty("user.home"), "git-checkouts").toString();
        }
        return new GitLabConfig(url, token, base);
    }

    private static String require(Map<String, String> env, String name) {
        String value = env.getOrDefault(name, "").strip();
        if (value.isEmpty()) {
            throw new IllegalStateException(name + " environment variable is required");
        }
        return value;
    }
}
