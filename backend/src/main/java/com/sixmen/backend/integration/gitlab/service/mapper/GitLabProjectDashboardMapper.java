package com.sixmen.backend.integration.gitlab.service.mapper;

import com.sixmen.backend.integration.gitlab.client.GitLabPageResult;
import com.sixmen.backend.integration.gitlab.client.GitLabProjectDashboardClient;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabAccessLevelResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabPageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabUserResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabLanguageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabMemberResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabProjectEventPushDataResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabProjectEventResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabProjectResponse;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class GitLabProjectDashboardMapper {

    /**
     * Converts the raw GitLab project payload into the public dashboard project response.
     */
    public GitLabProjectResponse toProjectResponse(GitLabProjectDashboardClient.GitLabProjectRecord project) {
        return new GitLabProjectResponse(
                project.projectId(),
                project.name(),
                project.pathWithNamespace(),
                project.description(),
                project.defaultBranch(),
                project.visibility(),
                project.archived(),
                project.lastActivityAt(),
                project.webUrl()
        );
    }

    /**
     * Converts the raw language percentage map into a sorted dashboard language list.
     */
    public List<GitLabLanguageResponse> toLanguageResponses(Map<String, Double> languages) {
        return languages.entrySet().stream()
                .map(entry -> new GitLabLanguageResponse(entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparing(GitLabLanguageResponse::percentage, Comparator.reverseOrder())
                        .thenComparing(GitLabLanguageResponse::name))
                .toList();
    }

    /**
     * Converts the raw GitLab member page into the public dashboard page response.
     */
    public GitLabPageResponse<GitLabMemberResponse> toMemberPage(
            GitLabPageResult<GitLabProjectDashboardClient.GitLabMemberRecord> page
    ) {
        return new GitLabPageResponse<>(
                page.content().stream().map(this::toMemberResponse).toList(),
                page.page(),
                page.size(),
                page.totalElements(),
                page.totalPages(),
                page.hasNext()
        );
    }

    /**
     * Converts the raw GitLab project event page into the public dashboard page response.
     */
    public GitLabPageResponse<GitLabProjectEventResponse> toEventPage(
            GitLabPageResult<GitLabProjectDashboardClient.GitLabProjectEventRecord> page
    ) {
        return new GitLabPageResponse<>(
                page.content().stream().map(this::toEventResponse).toList(),
                page.page(),
                page.size(),
                page.totalElements(),
                page.totalPages(),
                page.hasNext()
        );
    }

    private GitLabMemberResponse toMemberResponse(GitLabProjectDashboardClient.GitLabMemberRecord member) {
        return new GitLabMemberResponse(
                member.userId(),
                member.username(),
                member.name(),
                member.avatarUrl(),
                new GitLabAccessLevelResponse(member.accessLevel(), member.accessLevelDescription())
        );
    }

    private GitLabProjectEventResponse toEventResponse(GitLabProjectDashboardClient.GitLabProjectEventRecord event) {
        return new GitLabProjectEventResponse(
                event.eventId(),
                event.actionName(),
                event.targetId(),
                event.targetType(),
                event.targetTitle(),
                toUserResponse(event.author()),
                event.createdAt(),
                toPushDataResponse(event.pushData())
        );
    }

    private GitLabProjectEventPushDataResponse toPushDataResponse(
            GitLabProjectDashboardClient.GitLabProjectEventPushDataRecord pushData
    ) {
        if (pushData == null) {
            return null;
        }
        return new GitLabProjectEventPushDataResponse(
                pushData.commitCount(),
                pushData.action(),
                pushData.refType(),
                pushData.commitFrom(),
                pushData.commitTo(),
                pushData.ref()
        );
    }

    private GitLabUserResponse toUserResponse(GitLabProjectDashboardClient.GitLabUserRecord user) {
        if (user == null) {
            return null;
        }
        return new GitLabUserResponse(user.userId(), user.username(), user.name(), user.avatarUrl());
    }
}
