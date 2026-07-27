package com.sixmen.backend.ai.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.ai.client.GmsChatCompletionClient;
import com.sixmen.backend.ai.dto.AiNoticeAnalysisResponse;
import com.sixmen.backend.ai.dto.NoticeAnalysisResult;
import com.sixmen.backend.ai.entity.AiNoticeAnalysis;
import com.sixmen.backend.ai.exception.AiApiException;
import com.sixmen.backend.ai.repository.AiNoticeAnalysisRepository;
import com.sixmen.backend.ai.util.AiResponseSanitizer;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 공지사항 원문을 GMS(gpt-4.1-nano)로 분석해 저장한다.
 *
 * <p>Mattermost outgoing webhook과 {@code POST /api/ai/notices}가 동일한 경로를 공유한다
 * (`ai/docs/IMPLEMENTATION_PLAN.md` 참조).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AiNoticeAnalysisService {

    private static final DateTimeFormatter CURRENT_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private static final String SYSTEM_PROMPT = """
            너는 조직의 대시보드 시스템을 위해 공지사항 데이터를 전문적으로 분석하는 AI야.
            공지글의 내용을 분석해서 중요도 판단, 기한 추출, 핵심 요약, 정밀 키워드 3~4개를 추출하는 역할을 맡아.

            [엄격한 출력 규칙]
            1. 반드시 제시된 JSON 스키마 형식으로만 응답해.
            2. 마크다운 코드 블록(예: ```json ... ```)을 절대로 사용하지 마.
            3. 인사말, 부연 설명, 설명글은 완전히 제외하고 순수 JSON 텍스트만 출력해.
            """;

    private static final String USER_PROMPT_TEMPLATE = """
            [현재 기준 시각]
            오늘 날짜 및 시간: %s (형식: YYYY-MM-DDTHH:mm:ss)

            [분석할 공지사항 본문]
            "%s"

            [상세 분석 가이드라인]
            1. "is_important" (중요도 - boolean):
                - 기한 내에 제출, 제출물 작성, 설문 응답 등 필수적으로 수행해야 하는 행동이 있다면 true.
                - 단순 전달, 뉴스, 자율 참여형 단순 안내글이라면 false.

            2. "deadline" (마감 기한 - string 또는 null):
                - 공지 본문에 언급된 제출/마감 기한을 추출해.
                - "내일까지", "이번주 금요일 18시까지" 같은 상대적인 표현은 [현재 기준 시각]을 기준으로 절대적인 날짜/시간으로 계산해.
                - 포맷: "YYYY-MM-DDTHH:mm:ss" (ISO-8601, 예: "2026-07-30T23:59:00")
                - 명확한 기한이 언급되지 않았다면 null 반환.

            3. "summary" (요약 - string):
                - 공지 핵심 내용을 1~2문장의 정중한 한국어(~해요체 또는 ~습니다체)로 요약해.

            4. "keywords" (핵심 키워드 - string 배열):
                - 공지를 가장 잘 대표하는 핵심 명사 키워드를 정확히 3~4개 추출해.

            [응답 JSON 스키마]
            {
            "is_important": boolean,
            "deadline": "string or null",
            "summary": "string",
            "keywords": ["string"]
            }
            """;

    private final GmsChatCompletionClient chatCompletionClient;
    private final AiNoticeAnalysisRepository repository;
    private final ObjectMapper objectMapper;

    @Transactional
    public AiNoticeAnalysisResponse analyze(String rawText) {
        String userPrompt = USER_PROMPT_TEMPLATE.formatted(LocalDateTime.now().format(CURRENT_TIME_FORMATTER), rawText);
        String rawResponse = chatCompletionClient.ask(SYSTEM_PROMPT, userPrompt);
        String sanitized = AiResponseSanitizer.sanitize(rawResponse);

        NoticeAnalysisResult result = parse(sanitized);

        AiNoticeAnalysis entity = AiNoticeAnalysis.of(
                rawText, result.important(), result.deadline(), result.summary(), result.keywords());
        repository.save(entity);

        return AiNoticeAnalysisResponse.from(entity);
    }

    private NoticeAnalysisResult parse(String sanitized) {
        try {
            return objectMapper.readValue(sanitized, NoticeAnalysisResult.class);
        } catch (JsonProcessingException e) {
            log.error("GMS 공지 분석 응답 파싱 실패", e);
            throw AiApiException.invalidResponse(e);
        }
    }
}
