package com.sixmen.backend.integration.mattermost.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class MattermostPropertiesTest {

    @EnableConfigurationProperties(MattermostProperties.class)
    private static class TestConfig {
    }

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TestConfig.class)
            .withPropertyValues(
                    "app.integration.mattermost.base-url=https://meeting.ssafy.com/",
                    "app.integration.mattermost.incoming-webhook-id=test-id"
            );

    @Test
    void bindsValuesFromAppIntegrationMattermostPrefix() {
        contextRunner.run(context -> {
            MattermostProperties properties = context.getBean(MattermostProperties.class);
            assertThat(properties.getBaseUrl()).isEqualTo("https://meeting.ssafy.com/");
            assertThat(properties.getIncomingWebhookId()).isEqualTo("test-id");
        });
    }
}
