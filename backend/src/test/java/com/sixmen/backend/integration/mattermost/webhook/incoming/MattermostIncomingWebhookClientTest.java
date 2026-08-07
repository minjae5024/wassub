package com.sixmen.backend.integration.mattermost.webhook.incoming;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.sixmen.backend.integration.mattermost.config.MattermostProperties;
import com.sixmen.backend.integration.mattermost.webhook.incoming.dto.MattermostMessagePayload;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class MattermostIncomingWebhookClientTest {

    private static final String BASE_URL = "https://meeting.ssafy.com/";
    private static final String WEBHOOK_ID = "test-token";

    @Test
    void send_postsPayload_toBaseUrlAndWebhookIdEndpoint() {
        RestClient.Builder restClientBuilder = RestClient.builder().baseUrl(BASE_URL);
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(restClientBuilder).build();
        RestClient mattermostRestClient = restClientBuilder.build();

        MattermostProperties properties = new MattermostProperties();
        properties.setBaseUrl(BASE_URL);
        properties.setIncomingWebhookId(WEBHOOK_ID);

        mockServer.expect(requestTo(BASE_URL + "hooks/" + WEBHOOK_ID))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        {"text": "배포가 완료되었습니다."}
                        """))
                .andRespond(withSuccess());

        MattermostIncomingWebhookClient client = new MattermostIncomingWebhookClient(mattermostRestClient, properties);

        client.send(new MattermostMessagePayload("배포가 완료되었습니다."));

        mockServer.verify();
    }
}
