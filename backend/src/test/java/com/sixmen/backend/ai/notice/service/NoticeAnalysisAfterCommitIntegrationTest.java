package com.sixmen.backend.ai.notice.service;

import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.sixmen.backend.ai.notice.client.NoticeAnalysisAiClient;
import com.sixmen.backend.ai.notice.repository.NoticeAnalysisRepository;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@code @TransactionalEventListener(AFTER_COMMIT)}가 실제로 커밋 이후에만 실행되는지 검증한다.
 *
 * <p>{@link SyncAsyncTestConfig}를 쓰지 않는다 — 동기 실행으로 바꾸면 커밋 시점과 리스너 실행
 * 시점의 순서 자체를 확인할 수 없다. 실제 비동기 상태를 유지한 채 Awaitility로 폴링한다
 * (mattermost-webhook-confirmed-decisions.md §3-15).
 */
@SpringBootTest
@ActiveProfiles("test")
class NoticeAnalysisAfterCommitIntegrationTest {

    @Autowired
    private NoticeAnalysisService noticeAnalysisService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private NoticeAnalysisRepository noticeAnalysisRepository;

    @MockitoBean
    private NoticeAnalysisAiClient noticeAnalysisAiClient;

    @AfterEach
    void cleanUp() {
        noticeAnalysisRepository.deleteAll();
    }

    @Test
    @DisplayName("onNoticeSaved_PENDING 저장 트랜잭션이 커밋되기 전_리스너가 실행되지 않는다")
    void dispatchListener_runsOnlyAfterTransactionCommits() {
        when(noticeAnalysisAiClient.dispatch(any(), any(), any())).thenReturn(true);
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);

        Long id = transactionTemplate.execute(status -> {
            Long noticeId = noticeAnalysisService.receiveNotice("channel-1", "채널1", "공지 원문", null, null);
            // 아직 커밋 전이므로 리스너가 실행되지 않았어야 한다.
            verifyNoInteractions(noticeAnalysisAiClient);
            return noticeId;
        });

        // 커밋 이후 비동기로 실행되므로 폴링으로 확인한다.
        await().atMost(Duration.ofSeconds(3))
                .untilAsserted(() -> verify(noticeAnalysisAiClient).dispatch(eq(id), eq("공지 원문"), eq("채널1")));
    }
}
