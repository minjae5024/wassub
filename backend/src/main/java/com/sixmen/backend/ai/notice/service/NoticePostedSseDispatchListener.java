package com.sixmen.backend.ai.notice.service;

import com.sixmen.backend.ai.notice.event.NoticeSavedEvent;
import com.sixmen.backend.notification.event.NoticePostedEvent;
import com.sixmen.backend.notification.eventbus.DashboardEventBus;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceStatus;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * {@link NoticeSavedEvent}를 받아 title을 SSE로 프론트에 즉시 push한다. {@link NoticeAnalysisDispatchListener}
 * (ai 서버 디스패치)와 별도 빈으로 둔다 — 둘 다 같은 이벤트를 트리거로 쓰되, 한쪽 실패가 다른 쪽을
 * 막으면 안 되기 때문이다.
 *
 * <p>classNumber가 특정 반이면 그 반 workspaceId들에만, null(전체공지)이면 ACTIVE 워크스페이스
 * 전체에 팬아웃한다. 워크스페이스 수만큼 {@code WorkspaceEvent}를 반복 발행하는 동기 I/O
 * (emitter.send())가 커밋 스레드를 막지 않도록 {@code @Async}로 뗀다.
 */
@Component
@RequiredArgsConstructor
public class NoticePostedSseDispatchListener {

    private final WorkspaceRepository workspaceRepository;
    private final DashboardEventBus eventBus;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onNoticeSaved(NoticeSavedEvent event) {
        List<Workspace> targets = event.classNumber() == null
                ? workspaceRepository.findAllByStatus(WorkspaceStatus.ACTIVE)
                : workspaceRepository.findAllByClassNumberAndStatus(event.classNumber(), WorkspaceStatus.ACTIVE);

        Instant occurredAt = Instant.now();
        for (Workspace workspace : targets) {
            eventBus.publish(new NoticePostedEvent(
                    workspace.getId(), event.noticeId(), event.title(), event.sourceUrl(), occurredAt));
        }
    }
}
