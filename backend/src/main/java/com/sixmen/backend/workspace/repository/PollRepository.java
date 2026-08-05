package com.sixmen.backend.workspace.repository;

import com.sixmen.backend.workspace.domain.Poll;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PollRepository extends JpaRepository<Poll, Long> {

    /** 종료 임박·최근 종료가 위로 오도록 종료 시각 내림차순. 진행/종료 분리는 서비스에서 한다. */
    List<Poll> findAllByWorkspaceIdOrderByClosesAtDesc(Long workspaceId);

    void deleteAllByWorkspaceId(Long workspaceId);
}
