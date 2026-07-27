package com.sixmen.backend.mattermost.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
public class MattermostRestClientConfig {

    @Bean
    public RestClient mattermostRestClient(MattermostProperties properties) {
        return RestClient.builder()
                .baseUrl(properties.getBaseUrl())
                .build();
    }
}
