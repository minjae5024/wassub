package com.sixmen.backend.workspace.service;

import com.sixmen.backend.workspace.domain.Poll;
import com.sixmen.backend.workspace.repository.PollOptionRepository;
import com.sixmen.backend.workspace.repository.PollRepository;
import com.sixmen.backend.workspace.repository.PollVoteRepository;
import com.sixmen.backend.workspace.repository.WorkspaceLinkRepository;
import com.sixmen.backend.workspace.repository.WorkspaceMemberCandidateRepository;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import com.sixmen.backend.workspace.repository.WorkspaceTodoRepository;
import com.sixmen.backend.workspace.repository.WorkspaceToolConnectionRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 워크스페이스에 종속된 행을 하나의 트랜잭션으로 삭제한다.
 *
 * <p>Why: 삭제 서비스가 자기 메서드를 호출하면 Spring 프록시를 우회해 트랜잭션이 적용되지 않는다.
 * 또한 GitLab 호출을 트랜잭션 안에 두면 외부 응답을 기다리는 동안 DB 커넥션을 점유한다.
 * 그래서 DB 삭제만 별도 컴포넌트로 분리한다.
 *
 * <p>도구 연동(Jira·Jenkins·Notion)이 워크스페이스 단위로 보관하는 행은 각
 * {@link WorkspaceResourceCleaner} 구현체가 지운다 — 여기서 워크스페이스 본체보다 먼저 호출한다.
 */
@Component
@RequiredArgsConstructor
public class WorkspaceDataEraser {

    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository memberRepository;
    private final WorkspaceMemberCandidateRepository candidateRepository;
    private final WorkspaceToolConnectionRepository connectionRepository;
    private final WorkspaceLinkRepository linkRepository;
    private final WorkspaceTodoRepository todoRepository;
    private final PollRepository pollRepository;
    private final PollOptionRepository pollOptionRepository;
    private final PollVoteRepository pollVoteRepository;
    private final List<WorkspaceResourceCleaner> cleaners;

    /**
     * 워크스페이스와 종속 데이터를 삭제한다. 연결 정보에는 암호화된 PAT와 웹훅 시크릿이 있어
     * 행을 남기지 않고 제거한다.
     *
     * @param workspaceId 삭제할 워크스페이스 ID
     */
    @Transactional
    public void erase(Long workspaceId) {
        linkRepository.deleteAllByWorkspaceId(workspaceId);
        todoRepository.deleteAllByWorkspaceId(workspaceId);
        erasePolls(workspaceId);
        cleaners.forEach(cleaner -> cleaner.eraseData(workspaceId));
        candidateRepository.deleteAllByWorkspaceId(workspaceId);
        connectionRepository.deleteAllByWorkspaceId(workspaceId);
        memberRepository.deleteAllByWorkspaceId(workspaceId);
        workspaceRepository.deleteById(workspaceId);
    }

    /** 투표 항목·표는 workspaceId를 갖지 않으므로 poll id로 먼저 지운 뒤 투표 본체를 삭제한다. */
    private void erasePolls(Long workspaceId) {
        List<Long> pollIds = pollRepository.findAllByWorkspaceIdOrderByClosesAtDesc(workspaceId).stream()
                .map(Poll::getId)
                .toList();
        if (!pollIds.isEmpty()) {
            pollVoteRepository.deleteAllByPollIdIn(pollIds);
            pollOptionRepository.deleteAllByPollIdIn(pollIds);
        }
        pollRepository.deleteAllByWorkspaceId(workspaceId);
    }
}
