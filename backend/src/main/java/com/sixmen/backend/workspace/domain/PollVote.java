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
 * 표 1건 — 한 사용자가 한 항목에 던진 투표. 복수 선택이면 한 사용자가 여러 행을 만든다.
 *
 * <p>중복 방지·재투표 교체({@code pollId,userId}로 삭제 후 재삽입)·집계·'내 선택' 조회를 행 단위로
 * 처리하려고 별도 테이블로 둔다. {@code pollId}/{@code optionId}/{@code userId}는 plain 컬럼이다.
 */
@Entity
@Table(name = "poll_votes", indexes = {
        @Index(name = "idx_poll_vote_poll", columnList = "poll_id"),
        @Index(name = "idx_poll_vote_poll_user", columnList = "poll_id,user_id")
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PollVote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "poll_id", nullable = false)
    private Long pollId;

    @Column(name = "option_id", nullable = false)
    private Long optionId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    public static PollVote create(Long pollId, Long optionId, Long userId) {
        PollVote vote = new PollVote();
        vote.pollId = pollId;
        vote.optionId = optionId;
        vote.userId = userId;
        return vote;
    }
}
