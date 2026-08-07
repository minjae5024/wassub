package com.sixmen.backend.ai.review.config;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.lang.reflect.Method;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class AiReviewAsyncExceptionHandlerTest {

    /** 시그니처만 필요한 더미. 실제 호출하지 않는다. */
    @SuppressWarnings("unused")
    private void dispatchMrReview(Long workspaceId, Long projectId, Long mrIid, String headSha) {
    }

    @Test
    @DisplayName("handleUncaughtException_비동기 실패_메서드명과 식별자를 ERROR로 남긴다")
    void handleUncaughtException_asyncFailure_logsMethodAndIdentifiers() throws Exception {
        // Why: @Async 예외는 호출부 try-catch에 잡히지 않는다. 이 핸들러가 유일한 추적 지점이라
        // 어느 MR이 유실됐는지 로그로 알 수 있어야 한다.
        Logger logger = (Logger) LoggerFactory.getLogger(AiReviewAsyncExceptionHandler.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        Method method = getClass().getDeclaredMethod(
                "dispatchMrReview", Long.class, Long.class, Long.class, String.class);

        new AiReviewAsyncExceptionHandler().handleUncaughtException(new IllegalStateException("FastAPI down"), method,
                        5L, 1373907L, 112L, "e66e4e0e");

        logger.detachAppender(appender);
        assertThat(appender.list).hasSize(1);
        ILoggingEvent event = appender.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.ERROR);
        assertThat(event.getFormattedMessage()).contains("dispatchMrReview").contains("112");
        assertThat(event.getThrowableProxy().getMessage()).isEqualTo("FastAPI down");
    }

    @Test
    @DisplayName("handleUncaughtException_인자가 없음_빈 목록으로 처리한다")
    void handleUncaughtException_noParams_handlesEmptyList() throws Exception {
        Logger logger = (Logger) LoggerFactory.getLogger(AiReviewAsyncExceptionHandler.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        Method method = getClass().getDeclaredMethod(
                "dispatchMrReview", Long.class, Long.class, Long.class, String.class);

        new AiReviewAsyncExceptionHandler().handleUncaughtException(new IllegalStateException("boom"), method);

        logger.detachAppender(appender);
        assertThat(appender.list).hasSize(1);
        assertThat(appender.list.get(0).getFormattedMessage()).contains("[]");
    }
}
