package com.sixmen.backend.workspace.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.notification.event.PollUpdated;
import com.sixmen.backend.notification.eventbus.DashboardEventBus;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import com.sixmen.backend.workspace.domain.Poll;
import com.sixmen.backend.workspace.domain.PollOption;
import com.sixmen.backend.workspace.domain.PollVote;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.domain.WorkspaceRole;
import com.sixmen.backend.workspace.dto.PollCreateRequest;
import com.sixmen.backend.workspace.dto.PollDetailResponse;
import com.sixmen.backend.workspace.dto.PollListResponse;
import com.sixmen.backend.workspace.dto.PollOptionResult;
import com.sixmen.backend.workspace.dto.PollSummaryResponse;
import com.sixmen.backend.workspace.dto.PollVoteRequest;
import com.sixmen.backend.workspace.repository.PollOptionRepository;
import com.sixmen.backend.workspace.repository.PollRepository;
import com.sixmen.backend.workspace.repository.PollVoteRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class PollServiceTest {

    private static final Long USER = 7L;
    private static final Long OTHER = 8L;
    private static final Long WS = 10L;

    @Mock
    private WorkspaceAuthorizationService authorizationService;
    @Mock
    private PollRepository pollRepository;
    @Mock
    private PollOptionRepository optionRepository;
    @Mock
    private PollVoteRepository voteRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private UserToolAccountRepository toolAccountRepository;
    @Mock
    private DashboardEventBus eventBus;

    @InjectMocks
    private PollService service;

    private Poll poll(Long id, Long workspaceId, Long creator, boolean multi, boolean anon, Instant closesAt) {
        Poll poll = Poll.create(workspaceId, creator, "title", multi, anon, closesAt);
        ReflectionTestUtils.setField(poll, "id", id);
        return poll;
    }

    private PollOption option(Long id, Long pollId, String content, int order) {
        PollOption option = PollOption.create(pollId, content, order);
        ReflectionTestUtils.setField(option, "id", id);
        return option;
    }

    private User user(Long id, String name) {
        User user = User.create(name, name + "@example.com");
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    private UserToolAccount toolAccount(Long userId, String displayName) {
        UserToolAccount account = mock(UserToolAccount.class);
        when(account.getUserId()).thenReturn(userId);
        when(account.getDisplayName()).thenReturn(displayName);
        return account;
    }

    private Instant future() {
        return Instant.now().plusSeconds(3600);
    }

    @Test
    @DisplayName("생성: 멤버 검증 후 투표·항목을 저장하고 PollUpdated(created)를 발행한다")
    void create_savesAndPublishes() {
        Poll saved = poll(1L, WS, USER, false, true, future());
        when(pollRepository.save(any(Poll.class))).thenReturn(saved);
        when(optionRepository.save(any(PollOption.class))).thenAnswer(i -> i.getArgument(0));
        when(optionRepository.findAllByPollIdOrderBySortOrderAscIdAsc(1L))
                .thenReturn(List.of(option(10L, 1L, "a", 0), option(11L, 1L, "b", 1)));
        when(voteRepository.findAllByPollId(1L)).thenReturn(List.of());

        PollDetailResponse res = service.create(USER, WS,
                new PollCreateRequest("제목", List.of("a", "b"), false, true, future()));

        verify(authorizationService).requireMember(USER, WS);
        verify(optionRepository, times(2)).save(any(PollOption.class));
        verify(eventBus).publish(any(PollUpdated.class));
        assertThat(res.options()).hasSize(2);
        assertThat(res.anonymous()).isTrue();
    }

    @Test
    @DisplayName("투표: 기존 표를 지우고 새 선택으로 교체하며 PollUpdated(voted)를 발행한다")
    void vote_replacesVotes() {
        Poll poll = poll(1L, WS, OTHER, true, true, future());
        when(pollRepository.findById(1L)).thenReturn(Optional.of(poll));
        when(optionRepository.findAllByPollIdOrderBySortOrderAscIdAsc(1L))
                .thenReturn(List.of(option(10L, 1L, "a", 0), option(11L, 1L, "b", 1)));
        when(voteRepository.findAllByPollId(1L)).thenReturn(List.of());
        when(voteRepository.save(any(PollVote.class))).thenAnswer(i -> i.getArgument(0));

        service.vote(USER, WS, 1L, new PollVoteRequest(List.of(10L, 11L)));

        verify(voteRepository).deleteAllByPollIdAndUserId(1L, USER);
        verify(voteRepository, times(2)).save(any(PollVote.class));
        verify(eventBus).publish(any(PollUpdated.class));
    }

    @Test
    @DisplayName("투표: 단일 선택 투표에 2개 이상을 보내면 400")
    void vote_singleSelectMultiple_badRequest() {
        Poll poll = poll(1L, WS, OTHER, false, false, future());
        when(pollRepository.findById(1L)).thenReturn(Optional.of(poll));

        assertThatThrownBy(() -> service.vote(USER, WS, 1L, new PollVoteRequest(List.of(10L, 11L))))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        verify(voteRepository, never()).save(any());
    }

    @Test
    @DisplayName("투표: 종료된 투표면 409")
    void vote_closed_conflict() {
        Poll poll = poll(1L, WS, OTHER, false, false, Instant.now().minusSeconds(1));
        when(pollRepository.findById(1L)).thenReturn(Optional.of(poll));

        assertThatThrownBy(() -> service.vote(USER, WS, 1L, new PollVoteRequest(List.of(10L))))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getStatus())
                .isEqualTo(HttpStatus.CONFLICT);
        verify(voteRepository, never()).deleteAllByPollIdAndUserId(any(), any());
    }

    @Test
    @DisplayName("투표: 이 투표의 항목이 아니면 400")
    void vote_unknownOption_badRequest() {
        Poll poll = poll(1L, WS, OTHER, true, false, future());
        when(pollRepository.findById(1L)).thenReturn(Optional.of(poll));
        when(optionRepository.findAllByPollIdOrderBySortOrderAscIdAsc(1L))
                .thenReturn(List.of(option(10L, 1L, "a", 0)));

        assertThatThrownBy(() -> service.vote(USER, WS, 1L, new PollVoteRequest(List.of(99L))))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        verify(voteRepository, never()).save(any());
    }

    @Test
    @DisplayName("삭제: 생성자도 OWNER도 아니면 403")
    void delete_notCreatorNotOwner_forbidden() {
        Poll poll = poll(1L, WS, OTHER, false, false, future());
        WorkspaceMember member = mock(WorkspaceMember.class);
        when(member.getRole()).thenReturn(WorkspaceRole.MEMBER);
        when(authorizationService.requireMember(USER, WS)).thenReturn(member);
        when(pollRepository.findById(1L)).thenReturn(Optional.of(poll));

        assertThatThrownBy(() -> service.delete(USER, WS, 1L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
        verify(pollRepository, never()).delete(any());
    }

    @Test
    @DisplayName("삭제: 생성자가 삭제하면 표·항목·투표를 지우고 PollUpdated(deleted)를 발행한다")
    void delete_byCreator_removesAndPublishes() {
        Poll poll = poll(1L, WS, USER, false, false, future());
        WorkspaceMember member = mock(WorkspaceMember.class);
        when(authorizationService.requireMember(USER, WS)).thenReturn(member);
        when(pollRepository.findById(1L)).thenReturn(Optional.of(poll));

        service.delete(USER, WS, 1L);

        verify(voteRepository).deleteAllByPollId(1L);
        verify(optionRepository).deleteAllByPollId(1L);
        verify(pollRepository).delete(poll);
        verify(eventBus).publish(any(PollUpdated.class));
    }

    @Test
    @DisplayName("상세: 다른 워크스페이스의 투표면 404")
    void detail_otherWorkspace_notFound() {
        Poll poll = poll(1L, 999L, OTHER, false, false, future());
        when(pollRepository.findById(1L)).thenReturn(Optional.of(poll));

        assertThatThrownBy(() -> service.detail(USER, WS, 1L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getStatus())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("상세: 비익명이면 도구 계정 display_name을 투표자 이름으로 쓰고 집계·내 선택을 반환한다")
    void detail_nonAnonymous_aggregates() {
        Poll poll = poll(1L, WS, OTHER, false, false, future());
        when(pollRepository.findById(1L)).thenReturn(Optional.of(poll));
        when(optionRepository.findAllByPollIdOrderBySortOrderAscIdAsc(1L))
                .thenReturn(List.of(option(10L, 1L, "고기", 0), option(11L, 1L, "회", 1)));
        when(voteRepository.findAllByPollId(1L)).thenReturn(List.of(
                PollVote.create(1L, 10L, USER), PollVote.create(1L, 10L, OTHER)));
        // users.name은 보완용. display_name이 있으면 이 값이 우선한다.
        when(userRepository.findAllById(any())).thenReturn(List.of(user(USER, "fallback"), user(OTHER, "fallback")));
        // 목은 먼저 만들어 변수에 담는다(중첩 stubbing이면 UnfinishedStubbingException).
        UserToolAccount accountA = toolAccount(USER, "김싸피");
        UserToolAccount accountB = toolAccount(OTHER, "이싸피");
        when(toolAccountRepository.findAllByUserIdInAndProvider(any(), eq(ToolProvider.GITLAB)))
                .thenReturn(List.of(accountA, accountB));

        PollDetailResponse res = service.detail(USER, WS, 1L);

        assertThat(res.options()).extracting(PollOptionResult::voteCount).containsExactly(2L, 0L);
        assertThat(res.options().get(0).voters()).containsExactlyInAnyOrder("김싸피", "이싸피");
        assertThat(res.mySelectedOptionIds()).containsExactly(10L);
    }

    @Test
    @DisplayName("목록: 종료된 투표는 결과로, 진행 중은 ongoing으로 분리한다")
    void list_splitsClosedAndOngoing() {
        Poll open = poll(2L, WS, OTHER, false, false, future());
        Poll closed = poll(1L, WS, OTHER, false, false, Instant.now().minusSeconds(10));
        when(pollRepository.findAllByWorkspaceIdOrderByClosesAtDesc(WS)).thenReturn(List.of(open, closed));
        when(voteRepository.findAllByPollIdIn(List.of(2L, 1L)))
                .thenReturn(List.of(PollVote.create(2L, 20L, USER)));

        PollListResponse res = service.list(USER, WS);

        assertThat(res.results()).extracting(PollSummaryResponse::id).containsExactly(1L);
        assertThat(res.ongoing()).extracting(PollSummaryResponse::id).containsExactly(2L);
        assertThat(res.ongoing().get(0).myVoted()).isTrue();
        assertThat(res.ongoing().get(0).participantCount()).isEqualTo(1L);
    }
}
