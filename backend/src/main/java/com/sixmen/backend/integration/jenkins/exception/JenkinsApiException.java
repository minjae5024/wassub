package com.sixmen.backend.integration.jenkins.exception;

import com.sixmen.backend.global.exception.BusinessException;
import java.util.List;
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

    /**
     * Script Console 호출이 CSRF crumb 부재로 403이 된 경우 — API 토큰 자리에 계정 비밀번호를 넣었다.
     *
     * <p>Jenkins는 <b>API 토큰 basic auth에만</b> crumb 검사를 건너뛴다. 그래서 비밀번호로는
     * 연결 검증(GET)이 200으로 통과하고 스크립트 실행(POST)만 403이 된다(실측). 인증 자체는
     * 이미 성공했으므로 {@link #unauthorized()}로 뭉치면 안 된다 — 사용자가 맞는 URL과 맞는
     * 계정을 계속 의심하게 된다.
     */
    public static JenkinsApiException apiTokenRequired() {
        return new JenkinsApiException(HttpStatus.BAD_GATEWAY,
                "Jenkins 계정 비밀번호가 아니라 API 토큰이 필요합니다. "
                        + "Jenkins → 사용자 → 설정 → API Token에서 발급해 주세요.");
    }

    /**
     * Script Console 실행 권한이 없는 계정으로 연동을 시도한 경우.
     *
     * <p>Jenkins가 {@code X-Required-Permission} 헤더로 알려준다(실측:
     * {@code hudson.model.Hudson.Administer}).
     */
    public static JenkinsApiException adminPermissionRequired() {
        return new JenkinsApiException(HttpStatus.BAD_GATEWAY,
                "Jenkins 계정에 Admin 권한이 없습니다. "
                        + "Overall/Administer 권한이 있는 계정의 API 토큰을 사용해 주세요.");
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

    /**
     * Jenkins 연동이 등록되지 않은 워크스페이스에 job 조회·주입을 요청한 경우.
     *
     * <p>연동 여부 자체는 {@code GET /connection}으로 확인할 수 있는 정보이므로 숨기지 않는다.
     * 웹훅 수신 경로가 연동 부재를 401로 응답하는 것과 다른데, 그쪽은 인증 없이 열려 있어
     * 워크스페이스 존재 여부가 새는 것을 막아야 하기 때문이다.
     */
    public static JenkinsApiException notConnected() {
        return new JenkinsApiException(HttpStatus.NOT_FOUND,
                "Jenkins 연동이 없습니다. 먼저 Jenkins 연동을 등록해 주세요.");
    }

    /** 연동 요청의 Jenkins URL이 허용되지 않는 형태. 사용자 입력 오류이므로 4xx다. */
    public static JenkinsApiException invalidUrl(String reason) {
        return new JenkinsApiException(HttpStatus.BAD_REQUEST, "Jenkins URL이 올바르지 않습니다. " + reason);
    }

    /** 빌드하려는 job이 Jenkins에 없다. 목록 조회 이후 삭제됐거나 이름이 틀린 경우다. */
    public static JenkinsApiException jobNotFound(String jobName) {
        return new JenkinsApiException(HttpStatus.NOT_FOUND,
                "Jenkins에 '" + jobName + "' job이 없습니다.");
    }

    /**
     * 조회하려는 빌드가 Jenkins에 없다.
     *
     * <p>Jenkins는 job이 없는 것과 빌드 번호가 없는 것을 <b>같은 404</b>로 답한다. 둘을 구분할 수
     * 없으므로 {@link #jobNotFound}를 쓰지 않고 두 경우를 함께 담는 메시지를 쓴다. 오래된 빌드는
     * Build Discarder가 지우므로 번호가 사라지는 것은 정상 동작이다.
     */
    public static JenkinsApiException buildNotFound(String jobName, int buildNumber) {
        return new JenkinsApiException(HttpStatus.NOT_FOUND,
                "Jenkins에서 '" + jobName + "' job의 #" + buildNumber + " 빌드를 찾을 수 없습니다.");
    }

    /**
     * 비활성(disabled) job을 빌드하려 한 경우.
     *
     * <p><b>Jenkins가 409를 준 것을 그대로 넘긴다.</b> 우리가 자체 판단으로 409를 만들지는 않는다 —
     * 우리 선검사로 막는 것은 {@link #passwordParameterUnsupported}·{@link #invalidChoice}처럼
     * 400이다. 그래서 409는 "Jenkins가 대상 상태를 이유로 거절했다"는 뜻으로만 쓰인다.
     */
    public static JenkinsApiException jobDisabled(String jobName) {
        return new JenkinsApiException(HttpStatus.CONFLICT,
                "'" + jobName + "' job이 비활성 상태라 빌드할 수 없습니다. Jenkins에서 활성화해 주세요.");
    }

    /**
     * 비밀 파라미터가 있는 job에 수동 빌드를 요청한 경우.
     *
     * <p>비밀값을 우리 API로 받으면 로그·에러 응답 어디에도 남지 않도록 전 구간을 보장해야 한다.
     * 받지 않는 편이 단순하고 안전하다.
     */
    public static JenkinsApiException passwordParameterUnsupported(String jobName) {
        return new JenkinsApiException(HttpStatus.BAD_REQUEST,
                "'" + jobName + "' job은 비밀 파라미터가 있어 대시보드에서 빌드할 수 없습니다. "
                        + "Jenkins에서 직접 빌드해 주세요.");
    }

    /**
     * 실패하지 않은 빌드에 로그 분석을 요청한 경우.
     *
     * <p>작업 타입이 {@code JENKINS_FAILURE_ANALYSIS}다 — 성공한 빌드를 넣으면 AI가 없는 원인을
     * 만들어 낸다. SaaS라 워크스페이스 수만큼 호출이 곱해지므로 서버에서도 막는다. 우리 선검사이므로
     * 409가 아니라 400이다({@link #jobDisabled} 참조).
     */
    public static JenkinsApiException buildNotFailed(String jobName, int buildNumber) {
        return new JenkinsApiException(HttpStatus.BAD_REQUEST,
                "'" + jobName + "' job의 #" + buildNumber + " 빌드는 실패한 빌드가 아니라 "
                        + "로그 분석을 요청할 수 없습니다.");
    }

    /**
     * 분석할 로그가 비어 있는 경우.
     *
     * <p>빈 로그로 분석을 걸면 AI가 엉뚱한 답을 내고 사용자는 그것을 신뢰한다. 시작하지 않는 편이 낫다.
     */
    public static JenkinsApiException logEmpty(String jobName, int buildNumber) {
        return new JenkinsApiException(HttpStatus.BAD_REQUEST,
                "'" + jobName + "' job의 #" + buildNumber + " 빌드에는 분석할 콘솔 로그가 없습니다.");
    }

    /**
     * 선택형 파라미터에 선택지 밖의 값을 준 경우.
     *
     * <p><b>값을 메시지에 담지 않는다.</b> 사용자 입력을 그대로 되돌려주지 않으려는 것이며,
     * 허용 목록만으로 무엇을 고쳐야 하는지 충분히 전달된다.
     */
    public static JenkinsApiException invalidChoice(String parameterName, List<String> choices) {
        return new JenkinsApiException(HttpStatus.BAD_REQUEST,
                "'" + parameterName + "' 파라미터는 " + choices + " 중 하나여야 합니다.");
    }

}
