package com.sixmen.backend.integration.notion.domain;

/** OAuth 시도마다 예측할 수 없는 state를 제공하는 순수 Java 경계다. */
@FunctionalInterface
public interface OAuthStateGenerator {

    /** 새 OAuth 시도에 사용할 state를 생성한다. */
    String generate();
}
