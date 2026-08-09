package com.sixmen.backend.integration.jira.service;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.jira.client.JiraApiClient;
import com.sixmen.backend.integration.jira.client.dto.JiraIssuesResponse;
import com.sixmen.backend.integration.jira.client.dto.JiraTransitionsResponse;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class JiraMergedIssueTransitionServiceTest {

    private static final Long WORKSPACE_ID = 5L;
    private static final Long USER_ID = 77L;
    private static final Long MR_IID = 112L;

    @Mock private JiraApiClient apiClient;
    @Mock private WorkspaceMemberRepository memberRepository;

    private JiraMergedIssueTransitionService service;

    @BeforeEach
    void setUp() throws NoSuchMethodException {
        service = new JiraMergedIssueTransitionService(apiClient, memberRepository);

        // WorkspaceMember의 기본 생성자는 PROTECTED다. 리플렉션으로 만든 뒤 필요한 필드만 채운다.
        WorkspaceMember member = org.springframework.beans.BeanUtils.instantiateClass(
                WorkspaceMember.class.getDeclaredConstructor());
        ReflectionTestUtils.setField(member, "userId", USER_ID);
        lenient().when(memberRepository.findFirstByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.of(member));
    }

    /** {@code to.statusCategory.key}가 목표 열을 정한다. 이름이 아니라 카테고리로 판단한다. */
    private JiraTransitionsResponse transitions(JiraTransitionsResponse.Transition... items) {
        return new JiraTransitionsResponse(List.of(items));
    }

    private JiraTransitionsResponse.Transition transition(String id, String name, String categoryKey) {
        return new JiraTransitionsResponse.Transition(id, name,
                new JiraTransitionsResponse.To(name, new JiraIssuesResponse.StatusCategory(categoryKey, name)));
    }

    @Test
    @DisplayName("제목에 이슈 키_완료 전이를 적용한다")
    void transitionToDone_keyInTitle_appliesTransition() {
        when(apiClient.availableTransitions(USER_ID, "S15P11A502-204"))
                .thenReturn(transitions(transition("31", "완료", "done")));

        service.transitionToDone(WORKSPACE_ID, MR_IID, "[S15P11A502-204] 자동 전이", "feature/no-key");

        verify(apiClient).applyTransition(USER_ID, "S15P11A502-204", "31");
    }

    @Test
    @DisplayName("제목에 키가 없으면_브랜치명에서 찾는다")
    void transitionToDone_keyOnlyInBranch_usesBranch() {
        when(apiClient.availableTransitions(USER_ID, "S15P11A502-77"))
                .thenReturn(transitions(transition("31", "완료", "done")));

        service.transitionToDone(WORKSPACE_ID, MR_IID, "키 없는 제목", "feature/S15P11A502-77-something");

        verify(apiClient).applyTransition(USER_ID, "S15P11A502-77", "31");
    }

    @Test
    @DisplayName("제목에 키가 여러 개_첫 번째만 옮긴다")
    void transitionToDone_multipleKeys_usesFirst() {
        // Why: 프론트가 MR 카드에 대표 키 하나를 보여주는 방식과 맞춘다(gitlab-view-model.ts).
        when(apiClient.availableTransitions(USER_ID, "S15P11A502-204"))
                .thenReturn(transitions(transition("31", "완료", "done")));

        service.transitionToDone(WORKSPACE_ID, MR_IID,
                "[S15P11A502-204][S15P11A502-205] 두 개", "feature/none");

        verify(apiClient).applyTransition(USER_ID, "S15P11A502-204", "31");
    }

    @Test
    @DisplayName("이슈 키가 없으면_Jira를 호출하지 않는다")
    void transitionToDone_noKey_doesNothing() {
        service.transitionToDone(WORKSPACE_ID, MR_IID, "그냥 제목", "feature/cleanup");

        verify(apiClient, never()).availableTransitions(anyLong(), anyString());
        verify(apiClient, never()).applyTransition(anyLong(), anyString(), anyString());
    }

    @Test
    @DisplayName("다른 프로젝트 키_우리 prefix가 아니면 무시한다")
    void transitionToDone_foreignKey_doesNothing() {
        // Why: 표시용이 아니라 실제로 이슈를 완료 처리하므로 prefix를 고정해 오탐을 막는다.
        service.transitionToDone(WORKSPACE_ID, MR_IID, "[ABC-1] 남의 이슈", "feature/ABC-1-x");

        verify(apiClient, never()).availableTransitions(anyLong(), anyString());
    }

    @Test
    @DisplayName("완료로 가는 전이가 없으면_적용하지 않는다")
    void transitionToDone_noDoneTransition_doesNotApply() {
        // 워크플로 제약이지 오류가 아니다. 조용히 넘어간다.
        when(apiClient.availableTransitions(USER_ID, "S15P11A502-204"))
                .thenReturn(transitions(transition("21", "진행 중", "indeterminate")));

        service.transitionToDone(WORKSPACE_ID, MR_IID, "[S15P11A502-204] 자동 전이", "feature/none");

        verify(apiClient, never()).applyTransition(anyLong(), anyString(), anyString());
    }

    @Test
    @DisplayName("워크스페이스 멤버가 없으면_Jira를 호출하지 않는다")
    void transitionToDone_noMember_doesNothing() {
        when(memberRepository.findFirstByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.empty());

        service.transitionToDone(WORKSPACE_ID, MR_IID, "[S15P11A502-204] 자동 전이", "feature/none");

        verify(apiClient, never()).availableTransitions(anyLong(), anyString());
    }

    @Test
    @DisplayName("Jira 호출이 실패해도_예외를 밖으로 던지지 않는다")
    void transitionToDone_apiFails_swallowsException() {
        // Why: Jira 전이 실패가 GitLab 웹훅 처리를 깨면 안 된다.
        when(apiClient.availableTransitions(USER_ID, "S15P11A502-204"))
                .thenThrow(new RuntimeException("Jira 502"));

        service.transitionToDone(WORKSPACE_ID, MR_IID, "[S15P11A502-204] 자동 전이", "feature/none");
        // 예외가 밖으로 나오지 않으면 성공이다.
    }
}
