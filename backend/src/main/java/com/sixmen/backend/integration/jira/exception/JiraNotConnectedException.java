package com.sixmen.backend.integration.jira.exception;

import com.sixmen.backend.global.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Jira 미연동 상태에서 위젯 API를 호출했을 때.
 *
 * <p>프론트는 이 404를 받으면 {@code GET /api/jira/connection}으로 연동 여부를 확인하고 연동
 * 버튼을 노출한다.
 */
public class JiraNotConnectedException extends BusinessException {

    public JiraNotConnectedException() {
        super(HttpStatus.NOT_FOUND, "Jira 연동이 필요합니다.");
    }
}
