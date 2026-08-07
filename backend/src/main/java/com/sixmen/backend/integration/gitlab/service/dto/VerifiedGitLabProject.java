package com.sixmen.backend.integration.gitlab.service.dto;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabProjectMember;
import java.util.List;

public record VerifiedGitLabProject(
        long projectId,
        String projectName,
        String namespaceId,
        String namespacePath,
        List<GitLabProjectMember> members
) {}
