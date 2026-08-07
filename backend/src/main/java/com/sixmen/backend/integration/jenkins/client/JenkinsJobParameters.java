package com.sixmen.backend.integration.jenkins.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/**
 * job의 파라미터 정의 조회 응답({@code /api/json?tree=property[...]}).
 *
 * @param property job에 붙은 JobProperty 목록. <b>파라미터와 무관한 항목이 섞여 온다</b> —
 *                 웹훅을 주입한 job이면 {@code HudsonNotificationProperty}가 함께 들어 있고,
 *                 그 항목에는 {@code parameterDefinitions}가 없다. 파라미터 없는 job은 빈 배열이다
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record JenkinsJobParameters(List<Property> property) {

    /** 파라미터 정의를 담고 있는 항목만 골라 펼친다. */
    public List<Definition> definitions() {
        if (property == null) {
            return List.of();
        }
        return property.stream()
                .map(Property::parameterDefinitions)
                .filter(definitions -> definitions != null)
                .flatMap(List::stream)
                .toList();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Property(List<Definition> parameterDefinitions) {}

    /**
     * @param type                  Jenkins 클래스 단순명 (예: {@code ChoiceParameterDefinition})
     * @param defaultParameterValue 기본값. {@code PasswordParameterDefinition}은
     *                              <b>{@code value} 키 자체를 주지 않는다</b>
     * @param choices               {@code ChoiceParameterDefinition}에만 있다
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Definition(
            String name,
            String type,
            String description,
            DefaultValue defaultParameterValue,
            List<String> choices
    ) {

        /**
         * 기본값을 문자열로 꺼낸다. 없으면 {@code null}이다.
         *
         * <p>Why: 빌드 요청은 어차피 문자열 맵으로 받으므로 여기서 문자열로 맞춘다.
         */
        public String defaultValueOrNull() {
            if (defaultParameterValue == null || defaultParameterValue.value() == null) {
                return null;
            }
            return String.valueOf(defaultParameterValue.value());
        }
    }

    /**
     * @param value 기본값. <b>타입이 고정이 아니다</b> — 문자열로도 boolean으로도 온다
     *              ({@code BooleanParameterDefinition}은 JSON {@code true}를 준다). 그래서
     *              {@code Object}로 받는다. {@code JsonNode}는 쓸 수 없다 — RestClient의 본문
     *              변환기는 Jackson 3({@code tools.jackson})이라 Jackson 2 타입을 모른다
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DefaultValue(Object value) {}
}
