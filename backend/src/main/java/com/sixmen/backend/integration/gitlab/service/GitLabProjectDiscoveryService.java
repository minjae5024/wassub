package com.sixmen.backend.integration.gitlab.service;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabProject;
import com.sixmen.backend.integration.gitlab.service.dto.ProjectCandidateResponse;
import com.sixmen.backend.integration.gitlab.service.dto.VerifiedGitLabProject;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 워크스페이스 연동 후보 프로젝트 추천 및 선택 프로젝트 검증 서비스.
 */
@Service
@RequiredArgsConstructor
public class GitLabProjectDiscoveryService {

    private static final int MAINTAINER_ACCESS_LEVEL = 40;
    private static final Pattern OFFICIAL_NAME = Pattern.compile("^S\\d{2}P\\d{2}[A-Z]\\d{3}$");
    private static final Pattern OFFICIAL_NAMESPACE_PATH = Pattern.compile("^s\\d+-.+-sub\\d+$");
    // Why: 트랙 문자 뒤 3자리 중 마지막이 아니라 "첫" 자리가 반 번호다(예: A502 -> 5반).
    private static final Pattern CLASS_NUMBER_PATTERN = Pattern.compile("^S\\d{2}P\\d{2}[A-Z](\\d)\\d{2}$");

    private final GitLabApiClient client;

    /**
     * 사용자의 GitLab 프로젝트 중 연동 후보 프로젝트 목록을 점수(Score)순으로 정렬하여 추천한다.
     *
     * @param accessToken 사용자 GitLab OAuth Access Token
     * @return 추천 점수 내림차순 정렬된 프로젝트 후보 목록
     */
    public List<ProjectCandidateResponse> recommend(String accessToken) {
        List<GitLabProject> projects = client.findMaintainerProjects(accessToken);
        return projects.stream()
                .map(project -> toCandidate(project, score(project)))
                .sorted(Comparator.comparingInt(ProjectCandidateResponse::score).reversed()
                        .thenComparing(Comparator.comparing(ProjectCandidateResponse::lastActivityAt).reversed())
                        .thenComparingLong(ProjectCandidateResponse::projectId))
                .toList();
    }

    /**
     * 선택한 GitLab 프로젝트가 워크스페이스 연동 조건(보관소 아님, Maintainer 이상 권한)을 만족하는지 검증한다.
     *
     * @param accessToken 사용자 GitLab OAuth Access Token
     * @param projectId   검증할 GitLab 프로젝트 ID
     * @return 검증 완료된 프로젝트 및 구성원 정보
     */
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

    /**
     * GitLab 프로젝트명(예: {@code S15P11A502})에서 반 번호를 추출한다. SSAFY 명명 규칙을
     * 따르지 않는 프로젝트명(개인 레포 등)은 {@link Optional#empty()}를 반환한다.
     */
    public static Optional<Integer> parseClassNumber(String projectName) {
        Matcher matcher = CLASS_NUMBER_PATTERN.matcher(projectName);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        return Optional.of(Integer.parseInt(matcher.group(1)));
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
