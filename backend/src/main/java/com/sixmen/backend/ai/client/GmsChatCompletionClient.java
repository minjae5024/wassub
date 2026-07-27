package com.sixmen.backend.ai.client;

import com.sixmen.backend.ai.client.dto.ChatCompletionRequest;
import com.sixmen.backend.ai.client.dto.ChatCompletionResponse;
import com.sixmen.backend.ai.client.dto.ChatMessage;
import com.sixmen.backend.ai.config.AiProperties;
import com.sixmen.backend.ai.exception.AiApiException;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * GMS 게이트웨이(gpt-4.1-nano) 호출.
 *
 * <p>GMS는 {@code app.integration.ai.base-url}(https://gms.ssafy.io/gmsapi/) 뒤에 실제 업스트림
 * 도메인을 경로 세그먼트로 요구하는 리버스 프록시다({@code /gmsapi/{target-domain}/...}). OpenAI
 * 호환 엔드포인트는 target domain이 {@code api.openai.com}이어야 하며, 그 뒤에 OpenAI 공식 경로
 * ({@code /v1/chat/completions})가 이어진다. 요청/응답 파라미터는 OpenAI 공식 문서와 동일하다.
 * (실제 게이트웨이 호출로 직접 관측·확인함 — {@code /v1/chat/completions}만 붙이면
 * {@code "Target domain v1 is not allowed"} 403이 발생한다.)
 */
@Slf4j
@Component
public class GmsChatCompletionClient {

    private static final String CHAT_COMPLETIONS_PATH = "/api.openai.com/v1/chat/completions";

    private final RestClient aiRestClient;
    private final AiProperties properties;

    public GmsChatCompletionClient(@Qualifier("aiRestClient") RestClient aiRestClient, AiProperties properties) {
        this.aiRestClient = aiRestClient;
        this.properties = properties;
    }

    /**
     * system/user 메시지 한 쌍으로 GMS에 응답을 요청하고 첫 번째 choice의 텍스트를 반환한다.
     */
    public String ask(String systemPrompt, String userMessage) {
        ChatCompletionRequest request = new ChatCompletionRequest(
                properties.getModel(),
                List.of(ChatMessage.system(systemPrompt), ChatMessage.user(userMessage))
        );

        ChatCompletionResponse response;
        try {
            response = aiRestClient.post()
                    .uri(CHAT_COMPLETIONS_PATH)
                    .body(request)
                    .retrieve()
                    .body(ChatCompletionResponse.class);
        } catch (RestClientException e) {
            log.error("GMS 호출 실패", e);
            throw AiApiException.unavailable(e);
        }

        if (response == null || response.choicesOrEmpty().isEmpty()) {
            throw AiApiException.emptyResponse();
        }

        return response.choicesOrEmpty().get(0).message().content();
    }
}
