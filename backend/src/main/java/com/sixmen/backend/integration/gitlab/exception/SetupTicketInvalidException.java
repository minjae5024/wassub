package com.sixmen.backend.integration.gitlab.exception;

/**
 * setup ticket 이 만료되었거나 소유자가 일치하지 않을 때 발생한다.
 *
 * <p>Why: JWT 만료와 같은 401 로 내려보내면 클라이언트가 로그인 만료로 오인해 refresh 를
 * 시도하고, 실패 시 저장된 AT/RT 까지 지운다. 티켓 문제는 로그인 상태와 무관하므로 구분한다.
 */
public class SetupTicketInvalidException extends RuntimeException {

    public SetupTicketInvalidException() {
        super("Setup ticket is invalid or expired.");
    }
}
