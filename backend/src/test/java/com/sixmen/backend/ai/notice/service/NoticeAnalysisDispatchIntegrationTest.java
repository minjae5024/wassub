package com.sixmen.backend.ai.notice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.ai.notice.client.NoticeAnalysisAiClient;
import com.sixmen.backend.ai.notice.domain.NoticeAnalysis;
import com.sixmen.backend.ai.notice.domain.NoticeAnalysisStatus;
import com.sixmen.backend.ai.notice.repository.NoticeAnalysisRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 웹훅 수신 → PENDING 저장 → 이벤트 발행 → 리스너의 ai 서버 디스패치까지 실제 Spring 이벤트 버스로
 * 검증한다. {@link SyncAsyncTestConfig}로 {@code @Async}를 동기 실행시켜 결정론적으로 만든다.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(SyncAsyncTestConfig.class)
class NoticeAnalysisDispatchIntegrationTest {

    @Autowired
    private NoticeAnalysisService noticeAnalysisService;

    @Autowired
    private NoticeAnalysisRepository noticeAnalysisRepository;

    @MockitoBean
    private NoticeAnalysisAiClient noticeAnalysisAiClient;

    @AfterEach
    void cleanUp() {
        noticeAnalysisRepository.deleteAll();
    }

    @Test
    @DisplayName("receiveNotice_ai 서버 디스패치 성공_PENDING 상태를 유지한 채 dispatch가 호출된다")
    void receiveNotice_dispatchSucceeds_staysPending() {
        when(noticeAnalysisAiClient.dispatch(any(), any(), any())).thenReturn(true);

        Long id = noticeAnalysisService.receiveNotice("channel-1", "채널1", "공지 원문", null, null);

        NoticeAnalysis notice = noticeAnalysisRepository.findById(id).orElseThrow();
        assertThat(notice.getStatus()).isEqualTo(NoticeAnalysisStatus.PENDING);
        verify(noticeAnalysisAiClient).dispatch(eq(id), eq("공지 원문"), eq("채널1"));
    }

    @Test
    @DisplayName("receiveNotice_ai 서버 디스패치 자체가 실패_상태가 DISPATCH_FAILED로 바뀐다")
    void receiveNotice_dispatchFails_transitionsToDispatchFailed() {
        when(noticeAnalysisAiClient.dispatch(any(), any(), any())).thenReturn(false);

        Long id = noticeAnalysisService.receiveNotice("channel-1", "채널1", "공지 원문", null, null);

        NoticeAnalysis notice = noticeAnalysisRepository.findById(id).orElseThrow();
        assertThat(notice.getStatus()).isEqualTo(NoticeAnalysisStatus.DISPATCH_FAILED);
    }
}
