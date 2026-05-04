package com.onprem.mcp.git.local;

import com.onprem.mcp.git.config.GitLabConfig;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;

public class LocalGitService {

    private static final Logger log = LoggerFactory.getLogger(LocalGitService.class);

    private final GitLabConfig config;
    private final UsernamePasswordCredentialsProvider creds;

    public LocalGitService(GitLabConfig config) {
        this.config = config;
        this.creds = new UsernamePasswordCredentialsProvider("oauth2", config.accessToken());
    }

    public String checkout(String projectPath, String branch, String targetDirectory)
            throws IOException, GitAPIException {
        File dir = new File(targetDirectory);
        return new File(dir, ".git").exists()
                ? fetchAndCheckout(dir, branch)
                : cloneRepo(projectPath, branch, dir);
    }

    private String cloneRepo(String projectPath, String branch, File dir) throws GitAPIException {
        String repoUrl = config.gitLabUrl() + "/" + projectPath + ".git";
        log.info("Cloning {} @ {} → {}", repoUrl, branch, dir);
        dir.mkdirs();
        try (Git ignored = Git.cloneRepository()
                .setURI(repoUrl)
                .setDirectory(dir)
                .setBranch(branch)
                .setCredentialsProvider(creds)
                .call()) {
            return "Cloned '%s' branch '%s' → %s".formatted(projectPath, branch, dir.getAbsolutePath());
        }
    }

    private String fetchAndCheckout(File dir, String branch) throws IOException, GitAPIException {
        log.info("Fetch + checkout '{}' in {}", branch, dir);
        try (Git git = Git.open(dir)) {
            git.fetch().setCredentialsProvider(creds).call();

            boolean localExists = git.branchList().call().stream()
                    .anyMatch(r -> r.getName().equals("refs/heads/" + branch));

            if (localExists) {
                git.checkout().setName(branch).call();
                git.pull().setCredentialsProvider(creds).call();
            } else {
                git.checkout()
                        .setCreateBranch(true)
                        .setName(branch)
                        .setStartPoint("origin/" + branch)
                        .call();
            }
            return "Checked out branch '%s' in %s".formatted(branch, dir.getAbsolutePath());
        }
    }
}
