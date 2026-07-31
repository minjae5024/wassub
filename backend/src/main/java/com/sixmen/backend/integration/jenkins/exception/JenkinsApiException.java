package com.sixmen.backend.integration.jenkins.exception;

import com.sixmen.backend.global.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Jenkins API 호출 실패. Jira의 {@link com.sixmen.backend.integration.jira.exception.JiraApiException} 패턴을 따른다.
 *
 * <p>Jenkins 응답 본문은 내부 구현 정보이므로 메시지에 담지 않고 로그에만 남긴다.
 */
public class JenkinsApiException extends BusinessException {

    public JenkinsApiException(HttpStatus status, String message) {
        super(status, message);
    }

    public JenkinsApiException(HttpStatus status, String message, Throwable cause) {
        super(status, message, cause);
    }

    /** Jenkins URL·API Key 인증 실패. */
    public static JenkinsApiException unauthorized() {
        return new JenkinsApiException(HttpStatus.BAD_GATEWAY, "Jenkins 인증에 실패했습니다. URL과 API Key를 확인해 주세요.");
    }

    /** Jenkins 서버에 연결할 수 없는 경우(타임아웃, 네트워크 오류 등). */
    public static JenkinsApiException unreachable(Throwable cause) {
        return new JenkinsApiException(HttpStatus.BAD_GATEWAY, "Jenkins에 연결할 수 없습니다. URL을 확인해 주세요.", cause);
    }

    /** Jenkins 서버 오류(5xx). */
    public static JenkinsApiException serverError(Throwable cause) {
        return new JenkinsApiException(HttpStatus.BAD_GATEWAY, "Jenkins 서버 오류가 발생했습니다.", cause);
    }

    /**
     * Groovy Script Console 실행 실패. admin 권한 부족일 수 있다.
     *
     * <p><b>{@code detail}에 외부 응답 본문을 넘기지 마라.</b> 이 메시지는
     * {@code GlobalExceptionHandler}가 {@code ErrorResponse}에 담아 호출자에게 그대로 돌려준다.
     * 사용자가 지정한 임의 URL의 응답을 되돌려주면 SSRF 유출 경로가 된다. 본문은 로그에만 남긴다.
     */
    public static JenkinsApiException scriptFailed(String detail) {
        return new JenkinsApiException(HttpStatus.BAD_GATEWAY,
                "Jenkins Script 실행에 실패했습니다. Admin 권한 API Key가 필요합니다. 오류: " + detail);
    }

    /** 연동 요청의 Jenkins URL이 허용되지 않는 형태. 사용자 입력 오류이므로 4xx다. */
    public static JenkinsApiException invalidUrl(String reason) {
        return new JenkinsApiException(HttpStatus.BAD_REQUEST, "Jenkins URL이 올바르지 않습니다. " + reason);
    }

}
