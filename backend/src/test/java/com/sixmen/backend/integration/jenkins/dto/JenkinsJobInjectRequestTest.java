package com.sixmen.backend.integration.jenkins.dto;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

/**
 * 주입·제거 요청 본문의 역직렬화와 대상 검증.
 *
 * <p>{@code all}을 생략한 단건 지정이 <b>파싱 단계에서 막히지 않는지</b>가 이 테스트의 핵심이다.
 * {@code boolean}으로 두었을 때 Jackson 3가 예외를 던져 400 {@code Invalid request}가 됐고,
 * 그 응답만으로는 원인을 알 수 없었다(2026-08-05 실측). 컨트롤러 테스트로는 이 경계가 드러나지
 * 않아 요청 본문 매핑을 직접 검증한다 — 본문 변환기와 같은 Jackson 3 {@link ObjectMapper}를 쓴다.
 */
class JenkinsJobInjectRequestTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void openValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    // ── 역직렬화 ───────────────────────────────────────────────────────────────

    @DisplayName("all을 생략한 단건 지정도 역직렬화된다")
    @Test
    void deserialize_withoutAllField_mapsToNotTargetingAll() {
        // given — 문서와 @Schema example이 안내하는 형태다
        String json = "{\"jobNames\":[\"be-ci\"]}";

        // when
        JenkinsJobInjectRequest request = objectMapper.readValue(json, JenkinsJobInjectRequest.class);

        // then
        assertThat(request.all()).isNull();
        assertThat(request.targetsAll()).isFalse();
        assertThat(request.distinctJobNames()).containsExactly("be-ci");
    }

    @DisplayName("jobNames를 생략한 전건 지정도 역직렬화된다")
    @Test
    void deserialize_withoutJobNames_mapsToTargetingAll() {
        // given
        String json = "{\"all\":true}";

        // when
        JenkinsJobInjectRequest request = objectMapper.readValue(json, JenkinsJobInjectRequest.class);

        // then
        assertThat(request.targetsAll()).isTrue();
        assertThat(request.distinctJobNames()).isEmpty();
    }

    @DisplayName("중복된 job 이름은 한 번만 남는다")
    @Test
    void distinctJobNames_duplicatedNames_deduplicates() {
        // given
        JenkinsJobInjectRequest request =
                new JenkinsJobInjectRequest(null, List.of("be-ci", "be-ci", "fe-ci"));

        // when & then
        assertThat(request.distinctJobNames()).containsExactly("be-ci", "fe-ci");
    }

    // ── 대상 검증 (ADR-0011 결정 4) ────────────────────────────────────────────

    @DisplayName("all 생략 + jobNames 지정은 검증을 통과한다")
    @Test
    void validate_jobNamesOnly_passes() {
        // given
        JenkinsJobInjectRequest request = new JenkinsJobInjectRequest(null, List.of("be-ci"));

        // when & then
        assertThat(validator.validate(request)).isEmpty();
    }

    @DisplayName("all=true 단독은 검증을 통과한다")
    @Test
    void validate_allOnly_passes() {
        // given
        JenkinsJobInjectRequest request = new JenkinsJobInjectRequest(true, null);

        // when & then
        assertThat(validator.validate(request)).isEmpty();
    }

    @DisplayName("all=true와 jobNames를 함께 주면 검증에 실패한다")
    @Test
    void validate_bothTargets_fails() {
        // given — 어느 쪽이 우선인지 호출자가 알 수 없다(ADR-0011 결정 4)
        JenkinsJobInjectRequest request = new JenkinsJobInjectRequest(true, List.of("be-ci"));

        // when & then
        assertThat(validator.validate(request)).isNotEmpty();
    }

    @DisplayName("대상을 하나도 주지 않으면 검증에 실패한다")
    @Test
    void validate_noTarget_fails() {
        // given — 아무 일도 하지 않는 요청이 200으로 성공하는 것을 막는다
        JenkinsJobInjectRequest request = new JenkinsJobInjectRequest(null, null);

        // when & then
        assertThat(validator.validate(request)).isNotEmpty();
    }

    @DisplayName("all=false에 빈 목록도 검증에 실패한다")
    @Test
    void validate_allFalseWithEmptyNames_fails() {
        // given
        JenkinsJobInjectRequest request = new JenkinsJobInjectRequest(false, List.of());

        // when & then
        assertThat(validator.validate(request)).isNotEmpty();
    }
}
