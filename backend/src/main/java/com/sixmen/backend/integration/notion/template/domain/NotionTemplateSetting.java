package com.sixmen.backend.integration.notion.template.domain;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "notion_template_settings", uniqueConstraints = @UniqueConstraint(
        name = "uk_notion_template_setting_workspace_purpose", columnNames = {"workspace_id", "purpose"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotionTemplateSetting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "workspace_id", nullable = false)
    private Long workspaceId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 64)
    private NotionDatabasePurpose purpose;

    @Column(name = "database_mapping_id", nullable = false)
    private Long databaseMappingId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String markdown;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    private NotionTemplateSetting(
            Long workspaceId,
            NotionDatabasePurpose purpose,
            Long databaseMappingId,
            String title,
            String markdown
    ) {
        this.workspaceId = requirePositive(workspaceId, "workspaceId");
        this.purpose = Objects.requireNonNull(purpose, "purpose is required");
        this.databaseMappingId = requirePositive(databaseMappingId, "databaseMappingId");
        this.title = requireTitle(title);
        this.markdown = requireMarkdown(markdown);
    }

    public static NotionTemplateSetting create(
            Long workspaceId,
            NotionDatabasePurpose purpose,
            Long databaseMappingId,
            String title,
            String markdown
    ) {
        return new NotionTemplateSetting(workspaceId, purpose, databaseMappingId, title, markdown);
    }

    public void update(Long databaseMappingId, String title, String markdown) {
        this.databaseMappingId = requirePositive(databaseMappingId, "databaseMappingId");
        this.title = requireTitle(title);
        this.markdown = requireMarkdown(markdown);
    }

    @PrePersist
    void prePersist() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = Instant.now();
    }

    private static Long requirePositive(Long value, String field) {
        if (value == null || value <= 0) {
            throw new IllegalArgumentException(field + " must be positive.");
        }
        return value;
    }

    private static String requireTitle(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("title must not be blank.");
        }
        String normalized = value.trim();
        if (normalized.length() > 200) {
            throw new IllegalArgumentException("title must be 200 characters or less.");
        }
        return normalized;
    }

    private static String requireMarkdown(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("markdown must not be blank.");
        }
        if (value.length() > 100_000) {
            throw new IllegalArgumentException("markdown must be 100000 characters or less.");
        }
        return value;
    }
}
