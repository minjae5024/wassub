package com.sixmen.backend.global.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 비동기 실행과 스케줄링 활성화.
 *
 * <p>웹훅 수신 후 캐시 무효화({@code @Async})와 웹훅 만료 갱신({@code @Scheduled})에 쓴다.
 */
@Configuration
@EnableAsync
@EnableScheduling
public class AsyncSchedulingConfig {
}
