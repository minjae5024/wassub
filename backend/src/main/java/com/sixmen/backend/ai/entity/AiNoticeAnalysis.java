package com.sixmen.backend.ai.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * GMS(gpt-4.1-nano)가 분석한 공지사항 결과 1건.
 *
 * <p>{@code rawText}는 스펙에 없는 필드지만, 분석 결과만 있고 원문이 없으면 추적/재현이
 * 불가능해서 추가했다 (`ai/docs/IMPLEMENTATION_PLAN.md` §3).
 */
@Entity
@Table(name = "ai_notice_analyses")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class AiNoticeAnalysis {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "raw_text", nullable = false, columnDefinition = "TEXT")
    private String rawText;

    @Column(nullable = false)
    private boolean important;

    private LocalDateTime deadline;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String summary;

    @ElementCollection
    @CollectionTable(name = "ai_notice_analysis_keywords", joinColumns = @JoinColumn(name = "ai_notice_analysis_id"))
    @Column(name = "keyword")
    private List<String> keywords;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static AiNoticeAnalysis of(String rawText, boolean important, LocalDateTime deadline,
                                       String summary, List<String> keywords) {
        return new AiNoticeAnalysis(null, rawText, important, deadline, summary, keywords, Instant.now());
    }
}
