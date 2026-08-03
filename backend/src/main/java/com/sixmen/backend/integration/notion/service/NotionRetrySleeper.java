package com.sixmen.backend.integration.notion.service;

import java.time.Duration;

/** Notion rate-limit 재시도 대기를 실제 시간 처리와 분리하는 경계다. */
@FunctionalInterface
public interface NotionRetrySleeper {

    /** 지정된 대기 시간 이후에만 다음 provider 호출을 허용한다. */
    void sleep(Duration duration);
}
