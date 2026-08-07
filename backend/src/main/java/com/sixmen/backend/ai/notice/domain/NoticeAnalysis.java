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

    // Why: 조회 시 채널 테이블과 join하지 않기 위해 저장 시점 classNumber를 그대로 박아둔다.
    // 채널-반 매핑이 나중에 바뀌어도 과거 공지의 분류는 저장 시점 값 그대로 보존된다.
    // null이면 전체공지.
    @Column(name = "class_number")
    private Integer classNumber;

    @Column(name = "raw_text", nullable = false, columnDefinition = "text")
    private String rawText;

    // Why: Mattermost 웹훅 payload의 teamDomain+postId로 조립한 게시물 permalink
    // (MattermostOutgoingWebhookService). 두 필드 중 하나라도 없으면 null.
    @Column(name = "source_url", length = 2048)
    private String sourceUrl;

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

    private NoticeAnalysis(String channelId, String channelName, String rawText, Integer classNumber,
            String sourceUrl, Instant createdAt) {
        this.channelId = requireText(channelId, "channelId");
        this.channelName = channelName;
        this.rawText = requireText(rawText, "rawText");
        this.classNumber = classNumber;
        this.sourceUrl = sourceUrl;
        this.status = NoticeAnalysisStatus.PENDING;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt은 필수입니다.");
    }

    /**
     * Mattermost 공지 수신 즉시 PENDING 상태로 새 분석 이력을 만든다. {@code channelName}은 ai 서버
     * 프롬프트 참고용으로만 쓰이는 optional 값이라 비어 있어도 된다. {@code classNumber}는 공지가
     * 올라온 채널의 반 번호(null이면 전체공지)다. {@code sourceUrl}은 웹훅 payload로 이 시점에만
     * 조립 가능한 값이라 즉시 저장한다.
     */
    public static NoticeAnalysis create(String channelId, String channelName, String rawText, Integer classNumber,
            String sourceUrl, Instant createdAt) {
        return new NoticeAnalysis(channelId, channelName, rawText, classNumber, sourceUrl, createdAt);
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
