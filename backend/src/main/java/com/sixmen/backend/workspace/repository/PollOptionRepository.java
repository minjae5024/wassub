package com.sixmen.backend.workspace.repository;

import com.sixmen.backend.workspace.domain.PollOption;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PollOptionRepository extends JpaRepository<PollOption, Long> {

    List<PollOption> findAllByPollIdOrderBySortOrderAscIdAsc(Long pollId);

    List<PollOption> findAllByPollIdIn(Collection<Long> pollIds);

    void deleteAllByPollId(Long pollId);

    void deleteAllByPollIdIn(Collection<Long> pollIds);
}
