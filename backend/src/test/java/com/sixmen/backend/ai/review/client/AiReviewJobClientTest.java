package com.sixmen.backend.ai.review.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import com.sixmen.backend.ai.review.client.dto.AiJobDispatchRequest;
import com.sixmen.backend.ai.review.config.AiReviewProperties;
import java.net.URI;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class AiReviewJobClientTest {

    private static final AiJobDispatchRequest REQUEST = new AiJobDispatchRequest(
            "job-1", "MR_REVIEW", 5L,
            Map.of("projectId", 1373907L, "mrIid", 112L, "headSha", "e66e4e0e"));

    private MockRestServiceServer server;
    private AiReviewJobClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:8000");
        server = MockRestServiceServer.bindTo(builder).build();
        AiReviewProperties properties = new AiReviewProperties();
        properties.setBaseUrl("http://localhost:8000");
        properties.setOutboundApiKey("test-outbound-key");
        client = new AiReviewJobClient(builder.build(), properties);
    }

    @Test
    @DisplayName("dispatch_FastAPI가 202 응답_true를 반환하고 계약대로 호출한다")
    void dispatch_accepted_returnsTrueAndSendsContract() {
        server.expect(requestTo(URI.create("http://localhost:8000/internal/ai/jobs")))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Api-Key", "test-outbound-key"))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.jobId").value("job-1"))
                .andExpect(jsonPath("$.jobType").value("MR_REVIEW"))
                .andExpect(jsonPath("$.workspaceId").value(5))
                .andExpect(jsonPath("$.target.mrIid").value(112))
                .andRespond(withStatus(HttpStatus.ACCEPTED));

        assertThat(client.dispatch(REQUEST)).isTrue();
        server.verify();
    }

    @Test
    @DisplayName("dispatch_FastAPI가 500 응답_예외를 삼키고 false를 반환한다")
    void dispatch_serverError_swallowsExceptionAndReturnsFalse() {
        // Why: 예외를 올리면 호출부 트랜잭션이 롤백돼 "전달을 시도했다"는 기록까지 사라진다.
        server.expect(requestTo(URI.create("http://localhost:8000/internal/ai/jobs")))
                .andRespond(withServerError());

        assertThat(client.dispatch(REQUEST)).isFalse();
    }
}
