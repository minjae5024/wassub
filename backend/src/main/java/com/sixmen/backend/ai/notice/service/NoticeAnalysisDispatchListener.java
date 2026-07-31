package com.sixmen.backend.ai.notice.service;

import com.sixmen.backend.ai.notice.client.NoticeAnalysisAiClient;
import com.sixmen.backend.ai.notice.domain.NoticeAnalysis;
import com.sixmen.backend.ai.notice.event.NoticeSavedEvent;
import com.sixmen.backend.ai.notice.repository.NoticeAnalysisRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * {@link NoticeSavedEvent}를 받아 ai 서버로 분석을 위탁한다.
 *
 * <p>{@link NoticeAnalysisService}와 별도 빈으로 둔다 — {@code @Async}는 프록시를 거쳐야 동작하는데,
 * 이벤트를 발행하는 {@code receiveNotice()}와 같은 빈에 있으면 self-invocation으로 무시된다
 * (mattermost-webhook-confirmed-decisions.md §3-3).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NoticeAnalysisDispatchListener {

    private final NoticeAnalysisRepository noticeAnalysisRepository;
    private final NoticeAnalysisAiClient noticeAnalysisAiClient;
    private final NoticeAnalysisService noticeAnalysisService;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onNoticeSaved(NoticeSavedEvent event) {
        NoticeAnalysis notice = noticeAnalysisRepository.findById(event.noticeId()).orElse(null);
        if (notice == null) {
            log.warn("디스패치 대상 공지 분석 이력을 찾을 수 없습니다: noticeId={}", event.noticeId());
            return;
        }

        boolean dispatched = noticeAnalysisAiClient.dispatch(event.noticeId(), notice.getRawText(), notice.getChannelName());
        if (!dispatched) {
            noticeAnalysisService.markDispatchFailed(event.noticeId());
        }
    }
}
