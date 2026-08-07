package com.sixmen.backend.integration.jenkins.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.sixmen.backend.integration.jenkins.service.JenkinsLogSnippet.Mode;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 픽스처의 모양은 실사용 Jenkins(2.568.1)의 실패 빌드 7건을 읽어 확인한 것이다.
 *
 * <p>{@code forDispatch_}로 시작하는 것이 정상 경로다 — <b>전문을 그대로 보낸다.</b> {@code extract_}
 * 쪽은 전문이 상한을 넘었을 때만 타는 폴백이고, 가장 중요한 회귀는
 * {@code extract_causeFarFromTail_...}이다 — {@code project-be-cd} #158은 원인이 끝에서 158줄 위에
 * 있어 "마지막 N줄" 방식으로는 잡히지 않았다.
 */
class JenkinsLogExtractorTest {

    /** {@link JenkinsLogExtractor}의 전송 상한. 이 값을 넘을 때만 좁힌다. */
    private static final int MAX_DISPATCH_BYTES = 128 * 1024;

    // ── 정상 경로: 전문 전송 ────────────────────────────────────────────────────

    @DisplayName("상한 안이면 콘솔 로그 전문을 그대로 보낸다")
    @Test
    void forDispatch_withinBudget_sendsFullLog() {
        // given: 골격 줄과 빈 줄이 섞인 로그. 전문이므로 아무것도 버리지 않는다
        String consoleText = String.join("\n",
                "[Pipeline] Start of Pipeline",
                "",
                "+ ./gradlew build",
                "java.lang.IllegalStateException: bean not found");

        // when
        JenkinsLogSnippet snippet = JenkinsLogExtractor.forDispatch(consoleText);

        // then
        assertThat(snippet.mode()).isEqualTo(Mode.FULL);
        assertThat(snippet.text()).isEqualTo(consoleText);
        assertThat(snippet.truncated()).isFalse();
        // 전문 경로는 [Pipeline] 골격도 지우지 않는다 — AI 파트가 전문을 받아 자기들이 처리한다
        assertThat(snippet.text()).contains("[Pipeline]");
    }

    @DisplayName("실측 최대(28.5KB)만큼의 로그도 전문으로 나간다")
    @Test
    void forDispatch_largestObservedLog_stillSendsFull() {
        // given: project-be-cd #158과 같은 규모 — 543줄, 줄당 52B로 약 28.5KB
        String consoleText = IntStream.rangeClosed(1, 543)
                .mapToObj(index -> "+ deploy step " + index + " ".repeat(35))
                .collect(Collectors.joining("\n"));
        assertThat(consoleText.getBytes(StandardCharsets.UTF_8).length)
                .isBetween(25_000, 32_000);

        // when
        JenkinsLogSnippet snippet = JenkinsLogExtractor.forDispatch(consoleText);

        // then
        assertThat(snippet.mode()).isEqualTo(Mode.FULL);
        assertThat(snippet.lineCount()).isEqualTo(543);
    }

    @DisplayName("전문이 상한을 넘으면 에러 앵커 기준으로 좁힌다")
    @Test
    void forDispatch_overBudget_fallsBackToAnchoredExtract() {
        // given: 상한을 넘기는 로그. 원인은 꼬리 밖에 둔다
        String filler = IntStream.rangeClosed(1, 3_000)
                .mapToObj(index -> "+ deploy step " + index + " ".repeat(40))
                .collect(Collectors.joining("\n"));
        String consoleText = filler.substring(0, 60_000)
                + "\njava.lang.NullPointerException: boom\n"
                + filler.substring(0, 90_000);
        assertThat(consoleText.getBytes(StandardCharsets.UTF_8).length)
                .isGreaterThan(MAX_DISPATCH_BYTES);

        // when
        JenkinsLogSnippet snippet = JenkinsLogExtractor.forDispatch(consoleText);

        // then
        assertThat(snippet.mode()).isEqualTo(Mode.ANCHORED);
        assertThat(snippet.text()).contains("java.lang.NullPointerException");
        assertThat(snippet.text().getBytes(StandardCharsets.UTF_8).length)
                .isLessThanOrEqualTo(MAX_DISPATCH_BYTES);
    }

    @DisplayName("보낼 로그가 없으면 EMPTY다")
    @ParameterizedTest(name = "\"{0}\"")
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\n\n\n"})
    void forDispatch_blankLog_returnsEmptyMode(String consoleText) {
        // when
        JenkinsLogSnippet snippet = JenkinsLogExtractor.forDispatch(consoleText);

        // then
        assertThat(snippet.mode()).isEqualTo(Mode.EMPTY);
        assertThat(snippet.isEmpty()).isTrue();
    }

    // ── 폴백 경로: 앵커 추출 ────────────────────────────────────────────────────

    @DisplayName("원인이 꼬리 밖에 있어도 앵커로 찾아낸다 (마지막 60줄로는 놓치는 경우)")
    @Test
    void extract_causeFarFromTail_findsCauseByAnchor() {
        // given: 원인(NullPointerException)이 끝에서 158줄 위에 있고, 꼬리는 결론 줄로 채워진 로그
        String consoleText = buildLog(
                200,
                "java.lang.NullPointerException: Cannot invoke \"UserService.find()\"",
                158);

        // when
        JenkinsLogSnippet snippet = JenkinsLogExtractor.extract(consoleText);

        // then
        assertThat(snippet.mode()).isEqualTo(Mode.ANCHORED);
        assertThat(snippet.text()).contains("java.lang.NullPointerException");
        // 꼬리 60줄에는 원인이 없다는 것도 함께 못 박는다 — 이 전제가 깨지면 픽스처가 무의미해진다
        assertThat(lastLines(consoleText, 60)).doesNotContain("java.lang.NullPointerException");
    }

    @DisplayName("앵커 줄 위 40줄과 아래 20줄을 함께 담는다")
    @Test
    void extract_anchorFound_keepsContextOnBothSides() {
        // given
        String consoleText = buildLog(200, "Caused by: java.io.IOException: disk full", 100);

        // when
        JenkinsLogSnippet snippet = JenkinsLogExtractor.extract(consoleText);

        // then: 앵커 1줄 + 앞 40 + 뒤 20
        assertThat(snippet.lineCount()).isEqualTo(61);
        assertThat(snippet.text()).contains("Caused by: java.io.IOException");
    }

    @DisplayName("[Pipeline] 골격 줄과 빈 줄은 버린다")
    @Test
    void extract_pipelineSkeletonLines_areDropped() {
        // given
        String consoleText = String.join("\n",
                "[Pipeline] Start of Pipeline",
                "[Pipeline] node",
                "",
                "+ ./gradlew build",
                "java.lang.IllegalStateException: bean not found",
                "\tat com.sixmen.Boot.main(Boot.java:12)");

        // when
        JenkinsLogSnippet snippet = JenkinsLogExtractor.extract(consoleText);

        // then
        assertThat(snippet.text()).doesNotContain("[Pipeline]");
        assertThat(snippet.lineCount()).isEqualTo(3);
        // 셸 트레이스는 무엇을 하다 실패했는지 알려주므로 남긴다
        assertThat(snippet.text()).contains("+ ./gradlew build");
    }

    @DisplayName("앵커를 못 찾으면 정제 후 마지막 60줄로 떨어진다")
    @Test
    void extract_noAnchor_fallsBackToTail() {
        // given: 앵커가 하나도 없는 로그 100줄
        String consoleText = IntStream.rangeClosed(1, 100)
                .mapToObj(index -> "Archiving artifacts step " + index)
                .collect(Collectors.joining("\n"));

        // when
        JenkinsLogSnippet snippet = JenkinsLogExtractor.extract(consoleText);

        // then
        assertThat(snippet.mode()).isEqualTo(Mode.TAIL);
        assertThat(snippet.lineCount()).isEqualTo(60);
        assertThat(snippet.text()).startsWith("Archiving artifacts step 41");
        assertThat(snippet.text()).endsWith("Archiving artifacts step 100");
    }

    @DisplayName("결론만 알려주는 문구는 앵커로 쓰지 않는다")
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            // 실측 7건에서 5·3·7회 나왔지만 전부 결론이다. 앵커로 쓰면 원인이 100줄 위에 있는
            // 배포 파이프라인에서 정확히 실패한다.
            "ERROR: script returned exit code 15",
            "Finished: FAILURE",
    })
    void extract_conclusionOnlyPhrases_areNotAnchors(String conclusionLine) {
        // given
        String consoleText = IntStream.rangeClosed(1, 100)
                .mapToObj(index -> "step " + index)
                .collect(Collectors.joining("\n")) + "\n" + conclusionLine;

        // when
        JenkinsLogSnippet snippet = JenkinsLogExtractor.extract(consoleText);

        // then
        assertThat(snippet.mode()).isEqualTo(Mode.TAIL);
    }

    @DisplayName("대소문자를 구분한다 — 컴파일러의 error: 는 앵커지만 Jenkins의 ERROR: 는 아니다")
    @Test
    void extract_lowerCaseErrorPrefix_isAnchor() {
        // given
        String consoleText = IntStream.rangeClosed(1, 100)
                .mapToObj(index -> "step " + index)
                .collect(Collectors.joining("\n"))
                + "\nsrc/main.ts:42:7 - error: Type 'string' is not assignable to 'number'";

        // when
        JenkinsLogSnippet snippet = JenkinsLogExtractor.extract(consoleText);

        // then
        assertThat(snippet.mode()).isEqualTo(Mode.ANCHORED);
        assertThat(snippet.text()).contains("error: Type 'string'");
    }

    @DisplayName("Gradle의 FAILED가 스택트레이스보다 뒤에 있어도 원인 줄을 집는다")
    @Test
    void extract_gradleFailedAfterStackTrace_prefersPrimaryAnchor() {
        // given: Gradle은 실패한 태스크마다 FAILED를 찍고 그것이 예외보다 뒤에 나온다(실측 형태)
        String consoleText = String.join("\n",
                "> Task :compileJava",
                "java.lang.NoSuchMethodError: JenkinsClient.fetchConsoleText()",
                "\tat com.sixmen.Boot.main(Boot.java:12)",
                "> Task :test FAILED",
                "BUILD FAILED in 12s");

        // when
        JenkinsLogSnippet snippet = JenkinsLogExtractor.extract(consoleText);

        // then: 2단 앵커(FAILED)가 더 뒤에 있지만 1단(NoSuchMethodError)을 먼저 쓴다
        assertThat(snippet.text()).contains("java.lang.NoSuchMethodError");
    }

    @DisplayName("1단 앵커가 없으면 2단 앵커로 잘라낸다")
    @Test
    void extract_onlySecondaryAnchor_stillAnchors() {
        // given
        String consoleText = IntStream.rangeClosed(1, 100)
                .mapToObj(index -> "step " + index)
                .collect(Collectors.joining("\n")) + "\n> Task :test FAILED";

        // when
        JenkinsLogSnippet snippet = JenkinsLogExtractor.extract(consoleText);

        // then
        assertThat(snippet.mode()).isEqualTo(Mode.ANCHORED);
        assertThat(snippet.text()).endsWith("> Task :test FAILED");
    }

    @DisplayName("긴 줄은 2000자로 자른다")
    @Test
    void extract_veryLongLine_isTruncatedPerLine() {
        // given: Docker 다이제스트나 base64 한 줄이 예산을 다 먹는 것을 막는다
        String consoleText = "sha256:" + "a".repeat(5_000) + "\njava.lang.Exception: boom";

        // when
        JenkinsLogSnippet snippet = JenkinsLogExtractor.extract(consoleText);

        // then
        String firstLine = snippet.text().split("\n")[0];
        assertThat(firstLine).hasSize(2_000);
    }

    @DisplayName("추출 결과가 상한을 넘으면 앞쪽 줄을 버리고 앵커 줄은 지킨다")
    @Test
    void extract_oversizedSnippet_dropsLeadingLinesAndKeepsAnchor() {
        // given: 한글 2000자 줄 40개. 한글은 UTF-8에서 3바이트라 줄당 6KB, 합계 약 240KB다 —
        // 문자 수로 셌다면 80,000자로 보여 상한 안이라고 오판한다
        String filler = IntStream.rangeClosed(1, 40)
                .mapToObj(index -> "가".repeat(2_000))
                .collect(Collectors.joining("\n"));
        String consoleText = filler + "\njava.lang.OutOfMemoryError: Java heap space";

        // when
        JenkinsLogSnippet snippet = JenkinsLogExtractor.extract(consoleText);

        // then
        assertThat(snippet.truncated()).isTrue();
        assertThat(snippet.text()).contains("java.lang.OutOfMemoryError");
        assertThat(snippet.text().getBytes(StandardCharsets.UTF_8).length)
                .isLessThanOrEqualTo(MAX_DISPATCH_BYTES);
    }

    @DisplayName("골격 줄만 있는 로그는 빈 스니펫이 된다")
    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"", "   ", "\n\n\n", "[Pipeline] node\n[Pipeline] }"})
    void extract_emptyOrSkeletonOnlyLog_returnsEmptySnippet(String consoleText) {
        // when
        JenkinsLogSnippet snippet = JenkinsLogExtractor.extract(consoleText);

        // then
        assertThat(snippet.isEmpty()).isTrue();
        assertThat(snippet.lineCount()).isZero();
        assertThat(snippet.mode()).isEqualTo(Mode.EMPTY);
    }

    // ── 픽스처 ─────────────────────────────────────────────────────────────────

    /**
     * {@code *-cd} 파이프라인 로그의 모양을 만든다 — {@code [Pipeline]} 골격이 섞여 있고, 원인 줄
     * 뒤로 정리 작업이 이어지다 결론 줄로 끝난다.
     *
     * @param totalLines      골격을 제외한 본문 줄 수
     * @param causeLine       원인 줄
     * @param causeFromBottom 원인 줄이 끝에서 몇 번째인지
     */
    private static String buildLog(int totalLines, String causeLine, int causeFromBottom) {
        StringBuilder log = new StringBuilder();
        int causeIndex = totalLines - causeFromBottom;
        for (int index = 1; index <= totalLines; index++) {
            if (index % 5 == 0) {
                log.append("[Pipeline] sh\n");
            }
            log.append(index == causeIndex ? causeLine : "+ deploy step " + index).append('\n');
        }
        log.append("ERROR: script returned exit code 15\n");
        log.append("Finished: FAILURE");
        return log.toString();
    }

    private static String lastLines(String text, int count) {
        String[] lines = text.split("\n");
        return String.join("\n",
                java.util.Arrays.copyOfRange(lines, Math.max(0, lines.length - count), lines.length));
    }
}
