package com.sixmen.backend.integration.gitlab.webhook.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record GitLabWebhookPayload(
        @JsonProperty("project_id") Long projectId,
        Project project,
        String ref,
        String before,
        String after,
        List<Commit> commits,
        @JsonProperty("object_attributes") ObjectAttributes objectAttributes
) {
    public Long resolvedProjectId() {
        return project != null && project.id() != null ? project.id() : projectId;
    }

    public record Project(Long id) {}
    public record Commit(String id) {}
    public record ObjectAttributes(Long iid, String action, @JsonProperty("author_id") Long authorId) {}
}
