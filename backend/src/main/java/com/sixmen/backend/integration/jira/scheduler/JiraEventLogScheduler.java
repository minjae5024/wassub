package com.sixmen.backend.integration.jira.scheduler;

import com.sixmen.backend.integration.jira.service.JiraEventLogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Jira 이벤트 로그 유지보수 스케줄러.
 *
 * <p>웹훅이 켜져 있으면 이벤트가 계속 쌓이므로 오래된 것을 하루 1회 정리한다.
 *
 * <p><b>웹훅 만료 갱신은 스케줄러가 하지 않는다.</b> 조회 기반(lazy)으로 바꿔 — 보드를 조회할 때
 * {@code JiraWebhookRegistry.registerFor}가 만료 임박이면 재등록한다. 그래서 <b>비활성 사용자의
 * 웹훅은 갱신되지 않아 30일 후 스스로 만료</b>되어 고아 웹훅이 남지 않는다.
 *
 * <p>단일 인스턴스 운영을 전제한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JiraEventLogScheduler {

    private final JiraEventLogService eventLogService;

    /** 매일 새벽 4시 30분 (Asia/Seoul). 사용량이 가장 적은 시간대다. */
    @Scheduled(cron = "0 30 4 * * *", zone = "Asia/Seoul")
    public void purgeOldEvents() {
        eventLogService.purgeOldEvents();
    }
}
