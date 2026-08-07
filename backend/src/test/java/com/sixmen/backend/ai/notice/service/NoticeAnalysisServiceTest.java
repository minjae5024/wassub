package com.sixmen.backend.ai.notice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.ai.notice.domain.NoticeAnalysis;
import com.sixmen.backend.ai.notice.domain.NoticeAnalysisStatus;
import com.sixmen.backend.ai.notice.dto.NoticeAnalysisResultRequest;
import com.sixmen.backend.ai.notice.event.NoticeSavedEvent;
import com.sixmen.backend.ai.notice.repository.NoticeAnalysisRepository;
import com.sixmen.backend.global.exception.BusinessException;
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
    @Mock private ApplicationEventPublisher eventPublisher;
    @InjectMocks private NoticeAnalysisService noticeAnalysisService;

    @Test
    @DisplayName("receiveNotice_공지 수신_PENDING으로 저장하고 NoticeSavedEvent를 발행한다")
    void receiveNotice_savesAsPendingAndPublishesEvent() {
        NoticeAnalysis saved = NoticeAnalysis.create("channel-1", "채널1", "공지 원문", Instant.now());
        ReflectionTestUtils.setField(saved, "id", 1L);
        when(noticeAnalysisRepository.save(any())).thenReturn(saved);

        Long id = noticeAnalysisService.receiveNotice("channel-1", "채널1", "공지 원문");

        assertThat(id).isEqualTo(1L);
        verify(eventPublisher).publishEvent(new NoticeSavedEvent(1L));
    }

    @Test
    @DisplayName("markDispatchFailed_ai 서버 호출 자체가 실패_상태가 DISPATCH_FAILED로 바뀐다")
    void markDispatchFailed_transitionsToDispatchFailed() {
        NoticeAnalysis notice = NoticeAnalysis.create("channel-1", "채널1", "공지 원문", Instant.parse("2026-07-29T00:00:00Z"));
        when(noticeAnalysisRepository.findById(1L)).thenReturn(Optional.of(notice));

        noticeAnalysisService.markDispatchFailed(1L);

        assertThat(notice.getStatus()).isEqualTo(NoticeAnalysisStatus.DISPATCH_FAILED);
    }

    @Test
    @DisplayName("applyResult_성공 결과 반영_상태가 PENDING에서 SUCCESS로 바뀌고 분석 결과가 채워진다")
    void applyResult_successResult_transitionsToSuccess() {
        NoticeAnalysis notice = NoticeAnalysis.create("channel-1", "채널1", "공지 원문", Instant.parse("2026-07-29T00:00:00Z"));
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
        NoticeAnalysis notice = NoticeAnalysis.create("channel-1", "채널1", "공지 원문", Instant.parse("2026-07-29T00:00:00Z"));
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
}
