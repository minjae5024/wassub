package com.sixmen.backend.workspace.repository;

import com.sixmen.backend.workspace.domain.PollVote;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PollVoteRepository extends JpaRepository<PollVote, Long> {

    List<PollVote> findAllByPollId(Long pollId);

    List<PollVote> findAllByPollIdIn(Collection<Long> pollIds);

    /** 재투표 교체 시 기존 표를 먼저 지운다. */
    void deleteAllByPollIdAndUserId(Long pollId, Long userId);

    void deleteAllByPollId(Long pollId);

    void deleteAllByPollIdIn(Collection<Long> pollIds);
}
