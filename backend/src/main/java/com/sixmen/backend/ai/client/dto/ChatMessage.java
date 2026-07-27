package com.sixmen.backend.ai.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * OpenAI Chat Completions의 message 객체.
 *
 * @see <a href="https://developers.openai.com/api/reference/resources/chat/subresources/completions/methods/create">
 *     OpenAI Chat Completions API</a>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ChatMessage(String role, String content) {

    public static ChatMessage system(String content) {
        return new ChatMessage("system", content);
    }

    public static ChatMessage user(String content) {
        return new ChatMessage("user", content);
    }
}
