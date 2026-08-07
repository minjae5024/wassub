package com.sixmen.backend.ai.notice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.ai.notice.domain.NoticeAnalysis;
import com.sixmen.backend.ai.notice.domain.NoticeAnalysisStatus;
import com.sixmen.backend.ai.notice.dto.NoticeAnalysisResultRequest;
import com.sixmen.backend.ai.notice.event.NoticeSavedEvent;
import com.sixmen.backend.ai.notice.repository.NoticeAnalysisRepository;
import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class NoticeAnalysisServiceTest {

    @Mock private NoticeAnalysisRepository noticeAnalysisRepository;
    @Mock private WorkspaceMemberRepository workspaceMemberRepository;
    @Mock private WorkspaceRepository workspaceRepository;
    @Mock private ApplicationEventPublisher eventPublisher;
    @InjectMocks private NoticeAnalysisService noticeAnalysisService;

    private static NoticeAnalysis notice(String rawText) {
        return NoticeAnalysis.create("channel-1", "채널1", rawText, 5, "https://example.com/pl/1", Instant.now());
    }

    @Test
    @DisplayName("receiveNotice_헤딩으로 시작하는 공지_PENDING으로 저장하고 헤딩 텍스트를 title로 실은 NoticeSavedEvent를 발행한다")
    void receiveNotice_headingText_savesAsPendingAndPublishesEventWithParsedTitle() {
        NoticeAnalysis saved = notice("## 8/5 특강 안내\n자세한 내용은 아래를 참고하세요.");
        ReflectionTestUtils.setField(saved, "id", 1L);
        when(noticeAnalysisRepository.save(any())).thenReturn(saved);

        Long id = noticeAnalysisService.receiveNotice(
                "channel-1", "채널1", "## 8/5 특강 안내\n자세한 내용은 아래를 참고하세요.", 5, "https://example.com/pl/1");

        assertThat(id).isEqualTo(1L);
        verify(eventPublisher).publishEvent(new NoticeSavedEvent(1L, "8/5 특강 안내", "https://example.com/pl/1", 5));
    }

    @Test
    @DisplayName("receiveNotice_멘션만 있는 메시지_저장하지 않고 null을 반환한다")
    void receiveNotice_mentionOnlyMessage_doesNotSaveAndReturnsNull() {
        Long id = noticeAnalysisService.receiveNotice("channel-1", "채널1", "@here", 5, null);

        assertThat(id).isNull();
        verify(noticeAnalysisRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    @DisplayName("markDispatchFailed_ai 서버 호출 자체가 실패_상태가 DISPATCH_FAILED로 바뀐다")
    void markDispatchFailed_transitionsToDispatchFailed() {
        NoticeAnalysis notice = notice("공지 원문");
        when(noticeAnalysisRepository.findById(1L)).thenReturn(Optional.of(notice));

        noticeAnalysisService.markDispatchFailed(1L);

        assertThat(notice.getStatus()).isEqualTo(NoticeAnalysisStatus.DISPATCH_FAILED);
    }

    @Test
    @DisplayName("applyResult_성공 결과 반영_상태가 PENDING에서 SUCCESS로 바뀌고 분석 결과가 채워진다")
    void applyResult_successResult_transitionsToSuccess() {
        NoticeAnalysis notice = notice("공지 원문");
        when(noticeAnalysisRepository.findById(1L)).thenReturn(Optional.of(notice));
        NoticeAnalysisResultRequest request = new NoticeAnalysisResultRequest(
                NoticeAnalysisStatus.SUCCESS, "요약", List.of("키워드1", "키워드2"), true, LocalDate.of(2026, 8, 1));

        noticeAnalysisService.applyResult(1L, request);

        assertThat(notice.getStatus()).isEqualTo(NoticeAnalysisStatus.SUCCESS);
        assertThat(notice.getSummary()).isEqualTo("요약");
        assertThat(notice.getKeywords()).containsExactly("키워드1", "키워드2");
        assertThat(notice.getActionRequired()).isTrue();
        assertThat(notice.getDeadline()).isEqualTo(LocalDate.of(2026, 8, 1));
        assertThat(notice.getAnalyzedAt()).isNotNull();
    }

    @Test
    @DisplayName("applyResult_실패 결과 반영_상태가 PENDING에서 FAILED로 바뀌고 나머지 필드는 비워진다")
    void applyResult_failedResult_transitionsToFailed() {
        NoticeAnalysis notice = notice("공지 원문");
        when(noticeAnalysisRepository.findById(1L)).thenReturn(Optional.of(notice));
        NoticeAnalysisResultRequest request = new NoticeAnalysisResultRequest(
                NoticeAnalysisStatus.FAILED, null, null, null, null);

        noticeAnalysisService.applyResult(1L, request);

        assertThat(notice.getStatus()).isEqualTo(NoticeAnalysisStatus.FAILED);
        assertThat(notice.getSummary()).isNull();
        assertThat(notice.getKeywords()).isNull();
        assertThat(notice.getActionRequired()).isNull();
        assertThat(notice.getDeadline()).isNull();
        assertThat(notice.getAnalyzedAt()).isNotNull();
    }

    @Test
    @DisplayName("applyResult_존재하지 않는 id_404 BusinessException을 던진다")
    void applyResult_idNotFound_throwsBusinessException() {
        when(noticeAnalysisRepository.findById(1L)).thenReturn(Optional.empty());
        NoticeAnalysisResultRequest request = new NoticeAnalysisResultRequest(
                NoticeAnalysisStatus.SUCCESS, "요약", List.of("키워드"), false, null);

        assertThatThrownBy(() -> noticeAnalysisService.applyResult(1L, request))
                .isInstanceOf(BusinessException.class)
                .extracting("status")
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("getForCurrentUser_워크스페이스에 참여한 사용자_소속 워크스페이스의 classNumber로 조회한다")
    void getForCurrentUser_userWithWorkspace_queriesByWorkspaceClassNumber() {
        Workspace workspace = Workspace.create("team", 5);
        ReflectionTestUtils.setField(workspace, "id", 10L);
        User user = User.create("hjw", "hjw@ssafy.com");
        ReflectionTestUtils.setField(user, "id", 1L);
        WorkspaceMember membership = WorkspaceMember.owner(workspace, user);
        when(workspaceMemberRepository.findAllByUserId(1L)).thenReturn(List.of(membership));
        when(workspaceRepository.findById(10L)).thenReturn(Optional.of(workspace));
        when(noticeAnalysisRepository.findByClassNumberIsNullOrClassNumberOrderByCreatedAtDesc(5))
                .thenReturn(List.of());

        noticeAnalysisService.getForCurrentUser(1L);

        verify(noticeAnalysisRepository).findByClassNumberIsNullOrClassNumberOrderByCreatedAtDesc(5);
    }

    @Test
    @DisplayName("getForCurrentUser_워크스페이스에 참여하지 않은 사용자_classNumber null(전체공지만)로 조회한다")
    void getForCurrentUser_userWithoutWorkspace_queriesByNullClassNumber() {
        when(workspaceMemberRepository.findAllByUserId(1L)).thenReturn(List.of());
        when(noticeAnalysisRepository.findByClassNumberIsNullOrClassNumberOrderByCreatedAtDesc(null))
                .thenReturn(List.of());

        noticeAnalysisService.getForCurrentUser(1L);

        verify(noticeAnalysisRepository).findByClassNumberIsNullOrClassNumberOrderByCreatedAtDesc(null);
    }
}
