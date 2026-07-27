package com.sixmen.backend.integration.jira.exception;

import com.sixmen.backend.global.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Jira API 호출 실패. 위젯-구현-계획 §4.7의 매핑을 그대로 따른다.
 *
 * <p>Jira 응답 본문은 내부 구현 정보이므로 메시지에 담지 않고 로그에만 남긴다.
 */
public class JiraApiException extends BusinessException {

    public JiraApiException(HttpStatus status, String message) {
        super(status, message);
    }

    public JiraApiException(HttpStatus status, String message, Throwable cause) {
        super(status, message, cause);
    }

    /** 사용자의 Jira 권한 부족. 재시도해도 동일하므로 해당 위젯만 실패시킨다. */
    public static JiraApiException forbidden() {
        return new JiraApiException(HttpStatus.FORBIDDEN, "Jira 접근 권한이 없습니다.");
    }

    /** 토큰 갱신까지 실패한 경우. 재연동이 필요하다. */
    public static JiraApiException unauthorized() {
        return new JiraApiException(HttpStatus.UNAUTHORIZED, "Jira 인증이 만료되었습니다. 다시 연동해 주세요.");
    }

    public static JiraApiException rateLimited() {
        return new JiraApiException(HttpStatus.TOO_MANY_REQUESTS, "Jira 호출량이 초과되었습니다. 잠시 후 다시 시도해 주세요.");
    }

    /** 5xx·타임아웃. 캐시 도입 후에는 stale 백업값 반환으로 대체한다. */
    public static JiraApiException unavailable(Throwable cause) {
        return new JiraApiException(HttpStatus.SERVICE_UNAVAILABLE, "Jira에 일시적으로 연결할 수 없습니다.", cause);
    }
}
