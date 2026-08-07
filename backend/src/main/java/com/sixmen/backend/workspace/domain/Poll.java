package com.sixmen.backend.workspace.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 워크스페이스 팀 투표 1건. 팀 공용이며 멤버 전원이 조회·투표한다.
 *
 * <p>항목은 {@link PollOption}, 표는 {@link PollVote}에 분리 저장한다 — 표는 중복 방지·재투표 교체·
 * 집계를 행 단위로 다뤄야 하기 때문이다. {@code workspaceId}는 물리 FK 없이 plain 컬럼으로 보관한다
 * (프로젝트 관례).
 */
@Entity
@Table(name = "workspace_polls",
        indexes = @Index(name = "idx_workspace_poll_workspace", columnList = "workspace_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Poll {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "workspace_id", nullable = false)
    private Long workspaceId;

    @Column(name = "creator_user_id", nullable = false)
    private Long creatorUserId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(name = "multi_select", nullable = false)
    private boolean multiSelect;

    @Column(name = "is_anonymous", nullable = false)
    private boolean anonymous;

    @Column(name = "closes_at", nullable = false)
    private Instant closesAt;

    public static Poll create(Long workspaceId, Long creatorUserId, String title,
                              boolean multiSelect, boolean anonymous, Instant closesAt) {
        Poll poll = new Poll();
        poll.workspaceId = workspaceId;
        poll.creatorUserId = creatorUserId;
        poll.title = title;
        poll.multiSelect = multiSelect;
        poll.anonymous = anonymous;
        poll.closesAt = closesAt;
        return poll;
    }

    /** 종료 시각을 지났으면 종료된 투표다. */
    public boolean isClosed(Instant now) {
        return !closesAt.isAfter(now);
    }

    public boolean isCreatedBy(Long userId) {
        return creatorUserId.equals(userId);
    }
}
