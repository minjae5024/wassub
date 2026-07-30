package com.sixmen.backend.integration.gitlab.service;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabProject;
import com.sixmen.backend.integration.gitlab.service.dto.ProjectCandidateResponse;
import com.sixmen.backend.integration.gitlab.service.dto.VerifiedGitLabProject;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class GitLabProjectDiscoveryService {

    private static final int MAINTAINER_ACCESS_LEVEL = 40;
    private static final Pattern OFFICIAL_NAME = Pattern.compile("^S\\d{2}P\\d{2}[A-Z]\\d{3}$");
    private static final Pattern OFFICIAL_NAMESPACE_PATH = Pattern.compile("^s\\d+-.+-sub\\d+$");

    private final GitLabApiClient client;

    public List<ProjectCandidateResponse> recommend(String accessToken) {
        List<GitLabProject> projects = client.findMaintainerProjects(accessToken);
        return projects.stream()
                .map(project -> toCandidate(project, score(project)))
                .sorted(Comparator.comparingInt(ProjectCandidateResponse::score).reversed()
                        .thenComparing(Comparator.comparing(ProjectCandidateResponse::lastActivityAt).reversed())
                        .thenComparingLong(ProjectCandidateResponse::projectId))
                .toList();
    }

    public VerifiedGitLabProject verifyForWorkspaceCreate(String accessToken, long projectId) {
        GitLabProject project = client.findProject(accessToken, projectId);
        if (project.archived()) {
            throw new IllegalArgumentException("GitLab project is archived");
        }
        if (project.projectAccessLevel() < MAINTAINER_ACCESS_LEVEL) {
            throw new IllegalArgumentException("GitLab project access level is below Maintainer");
        }
        return new VerifiedGitLabProject(project.id(), project.name(),
                String.valueOf(project.namespace().id()), project.namespace().fullPath(),
                client.findProjectMembers(accessToken, projectId));
    }

    private int score(GitLabProject project) {
        int score = 0;
        boolean officialName = OFFICIAL_NAME.matcher(project.name()).matches();
        boolean officialNamespace = "group".equals(project.namespace().kind())
                && OFFICIAL_NAMESPACE_PATH.matcher(project.namespace().fullPath()).matches();
        if (officialName) score += 100;
        if (officialNamespace) score += 50;
        if (project.projectAccessLevel() >= MAINTAINER_ACCESS_LEVEL) score += 20;
        if (isUnofficialSignal(project)) score -= 50;
        return score;
    }

    private boolean isUnofficialSignal(GitLabProject project) {
        String name = project.name().toLowerCase();
        if (name.contains("miniproject") || name.contains("instruction/") || name.contains("-study")) {
            return true;
        }
        return "user".equals(project.namespace().kind());
    }

    private ProjectCandidateResponse toCandidate(GitLabProject project, int score) {
        return new ProjectCandidateResponse(project.id(), project.name(), project.namespace().id(),
                project.namespace().fullPath(), project.lastActivityAt(), score, false);
    }
}
