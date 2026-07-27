package com.sixmen.backend.ai.exception;

import com.sixmen.backend.global.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * GMS(gpt-4.1-nano) 호출 실패. GMS 응답 본문은 내부 구현 정보이므로 메시지에 담지 않고 로그에만 남긴다.
 */
public class AiApiException extends BusinessException {

    public AiApiException(HttpStatus status, String message) {
        super(status, message);
    }

    public AiApiException(HttpStatus status, String message, Throwable cause) {
        super(status, message, cause);
    }

    /** 4xx/5xx 응답, 타임아웃 등 외부 연동 실패 공통 처리(api.md 502 정책). */
    public static AiApiException unavailable(Throwable cause) {
        return new AiApiException(HttpStatus.BAD_GATEWAY, "AI 서비스에 일시적으로 연결할 수 없습니다.", cause);
    }

    /** 응답은 받았으나 choices가 비어 있는 경우. */
    public static AiApiException emptyResponse() {
        return new AiApiException(HttpStatus.BAD_GATEWAY, "AI 서비스에 일시적으로 연결할 수 없습니다.");
    }

    /** 정제된 응답이 기대한 JSON 스키마로 파싱되지 않는 경우. */
    public static AiApiException invalidResponse(Throwable cause) {
        return new AiApiException(HttpStatus.BAD_GATEWAY, "AI 서비스 응답을 처리할 수 없습니다.", cause);
    }
}
