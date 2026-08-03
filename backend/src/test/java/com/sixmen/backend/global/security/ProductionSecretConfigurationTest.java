package com.sixmen.backend.global.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.StreamUtils;

/** 운영 프로필이 민감한 보안 값을 fallback 없이 환경 변수로 주입받는지 검증한다. */
class ProductionSecretConfigurationTest {

    @Test
    void requiresSecuritySecretsWithoutFallbackValues() throws IOException {
        String configuration = StreamUtils.copyToString(
                new ClassPathResource("application.yml").getInputStream(),
                StandardCharsets.UTF_8
        );

        assertThat(configuration)
                .contains("secret: ${JWT_SECRET}")
                .contains("key-base64: ${NOTION_TOKEN_ENCRYPTION_KEY_BASE64}")
                .contains("cookie-encryption-key-base64: ${NOTION_COOKIE_ENCRYPTION_KEY_BASE64}")
                .contains("encryption-key: ${OAUTH_TOKEN_ENCRYPTION_KEY}");
    }

    @Test
    void declaresAndInjectsOAuthTokenEncryptionKeyWithoutTrackedSecrets() throws IOException {
        Path infrastructureDirectory = Path.of("..", "infra");

        assertThat(Files.readString(Path.of(".example.env")))
                .contains("OAUTH_TOKEN_ENCRYPTION_KEY=");
        assertThat(Files.readString(infrastructureDirectory.resolve("docker-compose.dev.yml")))
                .contains("OAUTH_TOKEN_ENCRYPTION_KEY=${OAUTH_TOKEN_ENCRYPTION_KEY:-${INTEGRATION_TOKEN_ENCRYPTION_KEY}}");
        assertThat(Files.readString(infrastructureDirectory.resolve("docker-compose.prod.yml")))
                .contains("OAUTH_TOKEN_ENCRYPTION_KEY=${OAUTH_TOKEN_ENCRYPTION_KEY:-${INTEGRATION_TOKEN_ENCRYPTION_KEY}}");
    }
}
