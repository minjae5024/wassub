package com.sixmen.backend.workspace.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 투표 항목 1건. {@code pollId}는 물리 FK 없이 plain 컬럼으로 보관한다(프로젝트 관례).
 */
@Entity
@Table(name = "poll_options",
        indexes = @Index(name = "idx_poll_option_poll", columnList = "poll_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PollOption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "poll_id", nullable = false)
    private Long pollId;

    @Column(nullable = false, length = 100)
    private String content;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    public static PollOption create(Long pollId, String content, int sortOrder) {
        PollOption option = new PollOption();
        option.pollId = pollId;
        option.content = content;
        option.sortOrder = sortOrder;
        return option;
    }
}
