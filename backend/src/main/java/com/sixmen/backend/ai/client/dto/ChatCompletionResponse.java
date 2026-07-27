package com.sixmen.backend.ai.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/**
 * {@code POST /v1/chat/completions} 응답. 사용하는 필드만 매핑한다.
 *
 * @see <a href="https://developers.openai.com/api/reference/resources/chat/subresources/completions/methods/create">
 *     OpenAI Chat Completions API</a>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ChatCompletionResponse(List<Choice> choices) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Choice(ChatMessage message) {
    }

    public List<Choice> choicesOrEmpty() {
        return choices == null ? List.of() : choices;
    }
}
