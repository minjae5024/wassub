package com.sixmen.backend.integration.jira.scheduler;

import com.sixmen.backend.integration.jira.service.JiraEventLogService;
import com.sixmen.backend.integration.jira.service.JiraWebhookRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 웹훅 만료 갱신 스케줄러.
 *
 * <p>Jira 동적 웹훅은 등록 후 <b>30일이면 조용히 끊긴다.</b> 오류가 나지 않고 이벤트만 멈추므로
 * 갱신을 놓치면 알아채기 어렵다. 하루 1회 만료 7일 전인 것들을 연장한다.
 *
 * <p><b>단일 인스턴스 운영을 전제한다.</b> 기본 스케줄러는 스레드가 1개라 같은 작업이 자기 자신과
 * 겹치지 않고, 아래 두 작업도 시각이 달라 서로 겹치지 않는다. 그래서 중복 실행 방지 장치를 두지
 * 않는다. <b>인스턴스를 2대 이상으로 늘리면</b> 두 작업이 동시에 돌아 Jira 갱신 호출이 중복되므로,
 * 그때 분산 락(획득 토큰을 값으로 심고 compare-and-delete로 해제)을 도입한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JiraWebhookRefreshScheduler {

    private final JiraWebhookRegistry webhookRegistry;
    private final JiraEventLogService eventLogService;

    /** 매일 새벽 4시 (Asia/Seoul). 사용량이 가장 적은 시간대다. */
    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
    public void refreshExpiringWebhooks() {
        log.debug("웹훅 만료 갱신 스케줄러 시작");
        webhookRegistry.refreshExpiring();
    }

    /**
     * 오래된 이벤트 로그 정리. 웹훅이 켜져 있으면 이벤트는 계속 쌓이므로 상한이 필요하다.
     */
    @Scheduled(cron = "0 30 4 * * *", zone = "Asia/Seoul")
    public void purgeOldEvents() {
        eventLogService.purgeOldEvents();
    }
}
