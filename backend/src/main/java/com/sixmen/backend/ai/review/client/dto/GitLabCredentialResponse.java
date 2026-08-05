package com.sixmen.backend.ai.review.client.dto;

/**
 * ② GitLab credential 응답. FastAPI는 {@code pat} 필드만 읽는다.
 *
 * <p>GitLab base URL은 싣지 않는다 — FastAPI 설정에 이미 있고 인스턴스가 하나뿐이다.
 */
public record GitLabCredentialResponse(String pat) {
}
