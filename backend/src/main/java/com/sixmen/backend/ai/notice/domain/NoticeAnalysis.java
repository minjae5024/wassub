package com.sixmen.backend.ai.notice.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Mattermost 공지 채널 메시지 한 건에 대한 AI 분석 결과 이력. */
@Entity
@Table(name = "notice_analyses")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NoticeAnalysis {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "channel_id", nullable = false)
    private String channelId;

    @Column(name = "channel_name")
    private String channelName;

    @Column(name = "raw_text", nullable = false, columnDefinition = "text")
    private String rawText;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private NoticeAnalysisStatus status;

    @Column(columnDefinition = "text")
    private String summary;

    @JdbcTypeCode(SqlTypes.ARRAY)
    private List<String> keywords;

    @Column(name = "action_required")
    private Boolean actionRequired;

    private LocalDate deadline;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "analyzed_at")
    private Instant analyzedAt;

    private NoticeAnalysis(String channelId, String channelName, String rawText, Instant createdAt) {
        this.channelId = requireText(channelId, "channelId");
        this.channelName = channelName;
        this.rawText = requireText(rawText, "rawText");
        this.status = NoticeAnalysisStatus.PENDING;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt은 필수입니다.");
    }

    /**
     * Mattermost 공지 수신 즉시 PENDING 상태로 새 분석 이력을 만든다. {@code channelName}은 ai 서버
     * 프롬프트 참고용으로만 쓰이는 optional 값이라 비어 있어도 된다.
     */
    public static NoticeAnalysis create(String channelId, String channelName, String rawText, Instant createdAt) {
        return new NoticeAnalysis(channelId, channelName, rawText, createdAt);
    }

    /** AI 서버의 분석 완료(성공/실패) 결과를 한 번에 반영한다. */
    public void applyResult(
            NoticeAnalysisStatus status,
            String summary,
            List<String> keywords,
            Boolean actionRequired,
            LocalDate deadline,
            Instant analyzedAt
    ) {
        this.status = Objects.requireNonNull(status, "status는 필수입니다.");
        this.summary = summary;
        this.keywords = keywords;
        this.actionRequired = actionRequired;
        this.deadline = deadline;
        this.analyzedAt = Objects.requireNonNull(analyzedAt, "analyzedAt은 필수입니다.");
    }

    /** Spring → FastAPI 호출 자체가 실패했을 때 호출한다. GMS가 실행되지 않았으므로 분석 필드는 건드리지 않는다. */
    public void markDispatchFailed() {
        this.status = NoticeAnalysisStatus.DISPATCH_FAILED;
    }

    private static String requireText(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + "은 비어 있을 수 없습니다.");
        }
        return value;
    }
}
