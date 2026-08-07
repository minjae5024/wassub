package com.sixmen.backend.workspace.service;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WorkspaceDataEraserTest {

    private static final Long WORKSPACE_ID = 10L;

    @Mock
    private WorkspaceRepository workspaceRepository;
    @Mock
    private WorkspaceMemberRepository memberRepository;
    @Mock
    private WorkspaceMemberCandidateRepository candidateRepository;
    @Mock
    private WorkspaceToolConnectionRepository connectionRepository;
    @Mock
    private WorkspaceLinkRepository linkRepository;
    @Mock
    private WorkspaceTodoRepository todoRepository;
    @Mock
    private PollRepository pollRepository;
    @Mock
    private PollOptionRepository pollOptionRepository;
    @Mock
    private PollVoteRepository pollVoteRepository;
    @Mock
    private WorkspaceResourceCleaner jiraCleaner;
    @Mock
    private WorkspaceResourceCleaner notionCleaner;

    private WorkspaceDataEraser eraser;

    @Test
    @DisplayName("등록된 도구 cleaner를 모두 호출하고 워크스페이스 종속 행을 삭제한다")
    void erase_invokesCleanersAndDeletesWorkspaceRows() {
        eraser = new WorkspaceDataEraser(workspaceRepository, memberRepository, candidateRepository,
                connectionRepository, linkRepository, todoRepository, pollRepository, pollOptionRepository,
                pollVoteRepository, List.of(jiraCleaner, notionCleaner));
        when(pollRepository.findAllByWorkspaceIdOrderByClosesAtDesc(WORKSPACE_ID)).thenReturn(List.of());

        eraser.erase(WORKSPACE_ID);

        verify(jiraCleaner).eraseData(WORKSPACE_ID);
        verify(notionCleaner).eraseData(WORKSPACE_ID);
        verify(linkRepository).deleteAllByWorkspaceId(WORKSPACE_ID);
        verify(todoRepository).deleteAllByWorkspaceId(WORKSPACE_ID);
        verify(pollRepository).deleteAllByWorkspaceId(WORKSPACE_ID);
        verify(candidateRepository).deleteAllByWorkspaceId(WORKSPACE_ID);
        verify(connectionRepository).deleteAllByWorkspaceId(WORKSPACE_ID);
        verify(memberRepository).deleteAllByWorkspaceId(WORKSPACE_ID);
        verify(workspaceRepository).deleteById(WORKSPACE_ID);
    }
}
