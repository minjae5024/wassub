package com.sixmen.backend.integration.notion.security;

/** token 평문이 영속 계층으로 넘어가지 않도록 암호화 경계를 정의한다. */
public interface NotionTokenCipher {

    /** 지정한 token 용도에 결합된 인증 암호문을 생성한다. */
    String encrypt(String plaintext, NotionTokenPurpose purpose);

    /** 저장된 암호문이 지정한 token 용도와 일치할 때만 평문을 복원한다. */
    String decrypt(String ciphertext, NotionTokenPurpose purpose);
}
