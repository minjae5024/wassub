package com.sixmen.backend.ai.client.dto;

import java.util.List;

/**
 * {@code POST /v1/chat/completions} 요청 본문.
 *
 * @see <a href="https://developers.openai.com/api/reference/resources/chat/subresources/completions/methods/create">
 *     OpenAI Chat Completions API</a>
 */
public record ChatCompletionRequest(String model, List<ChatMessage> messages) {
}
