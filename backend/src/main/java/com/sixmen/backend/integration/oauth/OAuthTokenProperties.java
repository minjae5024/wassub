package com.sixmen.backend.integration.oauth;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "integration.oauth-token")
public record OAuthTokenProperties(String encryptionKey) {
}
