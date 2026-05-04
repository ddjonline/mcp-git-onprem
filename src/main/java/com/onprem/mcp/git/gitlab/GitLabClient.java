package com.onprem.mcp.git.gitlab;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.onprem.mcp.git.config.GitLabConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

public class GitLabClient {

    private static final Logger log = LoggerFactory.getLogger(GitLabClient.class);

    private final GitLabConfig config;
    private final ObjectMapper mapper;
    private final HttpClient http;

    public GitLabClient(GitLabConfig config, ObjectMapper mapper) {
        this.config = config;
        this.mapper = mapper;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(30))
                .build();
    }

    public JsonNode getProject(String projectPath) throws IOException, InterruptedException {
        return get(projectBase(projectPath));
    }

    public JsonNode compare(String projectPath, String from, String to) throws IOException, InterruptedException {
        String url = projectBase(projectPath) + "/repository/compare"
                + "?from=" + enc(from)
                + "&to=" + enc(to)
                + "&straight=false";
        return get(url);
    }

    public List<JsonNode> getCommits(String projectPath, String ref, int maxCommits) throws IOException, InterruptedException {
        List<JsonNode> all = new ArrayList<>();
        int page = 1;
        while (all.size() < maxCommits) {
            String url = projectBase(projectPath) + "/repository/commits"
                    + "?ref_name=" + enc(ref)
                    + "&per_page=100"
                    + "&page=" + page;
            JsonNode batch = get(url);
            if (!batch.isArray() || batch.isEmpty()) break;
            batch.forEach(all::add);
            if (batch.size() < 100) break;
            page++;
        }
        return all.subList(0, Math.min(all.size(), maxCommits));
    }

    public JsonNode createBranch(String projectPath, String branchName, String ref) throws IOException, InterruptedException {
        ObjectNode body = mapper.createObjectNode();
        body.put("branch", branchName);
        body.put("ref", ref);
        return post(projectBase(projectPath) + "/repository/branches", body);
    }

    public JsonNode createCommit(String projectPath, String branch, String message, JsonNode actions)
            throws IOException, InterruptedException {
        ObjectNode body = mapper.createObjectNode();
        body.put("branch", branch);
        body.put("commit_message", message);
        body.set("actions", actions);
        return post(projectBase(projectPath) + "/repository/commits", body);
    }

    private String projectBase(String projectPath) {
        return config.gitLabUrl() + "/api/v4/projects/" + enc(projectPath);
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private JsonNode get(String url) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("PRIVATE-TOKEN", config.accessToken())
                .header("Accept", "application/json")
                .GET()
                .timeout(Duration.ofSeconds(60))
                .build();
        return send(req);
    }

    private JsonNode post(String url, ObjectNode body) throws IOException, InterruptedException {
        String json = mapper.writeValueAsString(body);
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("PRIVATE-TOKEN", config.accessToken())
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .timeout(Duration.ofSeconds(60))
                .build();
        return send(req);
    }

    private JsonNode send(HttpRequest req) throws IOException, InterruptedException {
        log.debug("→ {} {}", req.method(), req.uri());
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() < 200 || res.statusCode() >= 300) {
            throw new IOException("GitLab API [%d]: %s".formatted(res.statusCode(), res.body()));
        }
        return mapper.readTree(res.body());
    }
}
