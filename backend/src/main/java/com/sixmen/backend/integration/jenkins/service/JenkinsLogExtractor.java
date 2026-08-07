package com.sixmen.backend.integration.jenkins.service;

import com.sixmen.backend.integration.jenkins.service.JenkinsLogSnippet.Mode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Jenkins 콘솔 로그에서 AI에 보낼 본문을 고른다.
 *
 * <p><b>기본은 전문이다</b> — AI 파트가 전문을 받아 자기들이 처리한다고 했다. 우리가 미리 줄여
 * 보내면 원인이 담긴 줄을 우리 판단으로 버리는 위험만 남는다.
 *
 * <p>다만 상한은 둔다({@link #MAX_DISPATCH_BYTES}). Jenkins가 얼마를 줄지 받아보기 전에 알 수 없고,
 * 큰 로그를 그대로 프롬프트에 실으면 LLM 토큰이 폭발한다. <b>상한을 넘을 때만</b> 에러 앵커 기준
 * 추출로 떨어진다.
 *
 * <p>앵커 추출이 "마지막 N줄"이 아닌 이유는 실측이다. 실사용 Jenkins의 실패 빌드 7건 중
 * {@code project-be-cd} #158과 {@code project-fe-cd} #142는 원인 표지가 끝에서 158줄·113줄 위에
 * 있었다. 꼬리에는 {@code ERROR: script returned exit code 15}와 {@code Finished: FAILURE}만 있다.
 *
 * <p><b>ANSI escape와 콘솔 노트는 다루지 않는다.</b> {@code consoleText}가 이미 제거해서 준다
 * (실측: 양쪽 모두 0줄). {@code logText/progressiveText}에는 섞여 오지만 그 경로는 쓰지 않는다.
 */
public final class JenkinsLogExtractor {

    /**
     * AI로 보낼 본문의 상한.
     *
     * <p>실측 로그의 최대가 28.5 KB였다. 그 4.5배를 상한으로 둔다 — 대략 3만 토큰 수준이라 컨텍스트에
     * 안전하고, 실사용 로그가 커져도 한동안 전문이 그대로 나간다. 읽기 상한
     * ({@code JenkinsClient.CONSOLE_TEXT_MAX_BYTES})과 막는 것이 다르다: 그쪽은 우리 서버의
     * 메모리·시간을, 이쪽은 프롬프트에 들어가는 양을 막는다.
     */
    private static final int MAX_DISPATCH_BYTES = 128 * 1024;
    /**
     * 원인이 있는 지점을 알려주는 문구. <b>등장 순서가 아니라 신뢰도로 두 단으로 나눈다.</b>
     *
     * <p>1단은 원인 자체를 담은 줄이다. 실측으로 확인된 것은 {@code Exception}(4/7)과
     * {@code not found}(3/7)이고 나머지는 예비다 — 이 팀 로그에 아직 나오지 않았을 뿐이라 빼지 않는다.
     * 못 찾으면 2단으로, 2단도 없으면 꼬리로 떨어지므로 틀린 앵커가 조용히 망가뜨리지는 않는다.
     */
    private static final List<String> PRIMARY_ANCHORS = List.of(
            "Exception", "Caused by:", "Traceback", "npm ERR!",
            // Why: Java의 Error 계열은 Exception을 포함하지 않는다 — NoSuchMethodError,
            // NoClassDefFoundError, StackOverflowError가 전부 여기서만 걸린다. 콜론까지 붙여야
            // "Errors: 0" 같은 집계 줄을 집지 않는다. TypeError:·SyntaxError:(JS)도 함께 걸린다.
            "Error:",
            "error:", "fatal:", "No such file", "Permission denied", "not found", "Killed");
    /**
     * 2단 — 실패를 알리지만 원인 문장 자체는 아닌 것들.
     *
     * <p><b>1단과 섞으면 안 된다.</b> Gradle은 실패한 태스크마다 {@code FAILED}를 찍고 그것이
     * 스택트레이스보다 <b>뒤에</b> 나온다. 뒤에서부터 찾는 규칙과 겹치면 원인 대신 결론을 집는다.
     */
    private static final List<String> SECONDARY_ANCHORS = List.of("BUILD FAILED", "FAILED");

    /*
     * 앵커로 쓰지 않는 문구: ERROR:, exit code, Finished:.
     *
     * 실측 7건에서 5·3·7회 나왔지만 전부 결론만 알려준다. 이것을 앵커로 쓰면 원인이 100줄 이상
     * 위에 있는 배포 파이프라인에서 정확히 실패한다.
     *
     * 그래서 앵커 매칭은 대소문자를 구분한다 — 1단의 error:는 컴파일러·린터가 찍는 원인 줄이고
     * ERROR:는 Jenkins가 찍는 결론 줄이다. 대소문자를 무시하면 이 구분이 사라진다.
     */

    private static final int LINES_BEFORE_ANCHOR = 40;
    private static final int LINES_AFTER_ANCHOR = 20;
    /** 앵커를 못 찾았을 때 쓰는 꼬리 줄 수. 앵커 기반 추출과 같은 총량(60줄)이다. */
    private static final int FALLBACK_LINES = 60;
    /** Jenkins Pipeline이 찍는 골격 줄. 실측: {@code *-cd} 로그에 63~66줄 있고 지우면 15~16% 줄어든다. */
    private static final String PIPELINE_MARKER = "[Pipeline]";
    /**
     * 추출 경로에서 한 줄의 최대 길이. Docker 다이제스트나 base64 한 줄이 예산을 다 먹는 것을 막는다
     * (실측: 60자 이상 base64가 7건 중 5건에 있었다).
     *
     * <p><b>전문 경로에는 적용하지 않는다</b> — 전문은 가공하지 않는다.
     */
    private static final int MAX_LINE_CHARS = 2_000;

    private JenkinsLogExtractor() {
    }

    /**
     * AI에 보낼 본문을 고른다. <b>전문이 상한 안이면 전문을 그대로 준다.</b>
     *
     * @param consoleText {@code GET {buildPath}consoleText}의 응답 전문
     * @return 전송할 본문. 로그가 비어 있으면 {@link Mode#EMPTY}
     */
    public static JenkinsLogSnippet forDispatch(String consoleText) {
        if (consoleText == null || consoleText.isBlank()) {
            return new JenkinsLogSnippet("", 0, Mode.EMPTY, false);
        }
        if (utf8Length(consoleText) <= MAX_DISPATCH_BYTES) {
            String text = consoleText.stripTrailing();
            return new JenkinsLogSnippet(text, countLines(text), Mode.FULL, false);
        }
        // 전문이 상한을 넘었다. 여기서만 우리 판단으로 좁힌다.
        return extract(consoleText);
    }

    /**
     * 에러 앵커를 뒤에서부터 찾아 그 줄 기준으로 잘라낸다. 앞쪽이 더 넓은 이유는 "무엇을 하다
     * 터졌는지"가 앵커 위에 있고 스택트레이스는 앵커 아래로 이어지기 때문이다.
     *
     * <p>{@link #forDispatch}가 상한을 넘었을 때만 부른다. 앵커를 못 찾으면 꼬리 60줄로 떨어진다.
     */
    static JenkinsLogSnippet extract(String consoleText) {
        List<String> lines = meaningfulLines(consoleText);
        if (lines.isEmpty()) {
            return new JenkinsLogSnippet("", 0, Mode.EMPTY, false);
        }

        int anchor = findAnchor(lines);
        int from;
        int to;
        if (anchor >= 0) {
            from = Math.max(0, anchor - LINES_BEFORE_ANCHOR);
            to = Math.min(lines.size(), anchor + LINES_AFTER_ANCHOR + 1);
        } else {
            from = Math.max(0, lines.size() - FALLBACK_LINES);
            to = lines.size();
        }

        List<String> selected = new ArrayList<>(lines.subList(from, to));
        boolean truncated = capToBudget(selected);
        return new JenkinsLogSnippet(String.join("\n", selected), selected.size(),
                anchor >= 0 ? Mode.ANCHORED : Mode.TAIL, truncated);
    }

    /**
     * 골격·빈 줄을 버리고 긴 줄을 자른다. <b>추출 경로에서만 쓴다.</b>
     *
     * <p><b>셸 트레이스({@code + docker build ...})는 남긴다.</b> 실측에서 {@code *-cd}에 17~21줄
     * 있었는데, 무엇을 실행하다 실패했는지를 그 줄이 알려준다.
     */
    private static List<String> meaningfulLines(String consoleText) {
        List<String> lines = new ArrayList<>();
        for (String raw : consoleText.split("\r?\n")) {
            String line = raw.stripTrailing();
            if (line.isBlank() || line.stripLeading().startsWith(PIPELINE_MARKER)) {
                continue;
            }
            lines.add(line.length() > MAX_LINE_CHARS ? line.substring(0, MAX_LINE_CHARS) : line);
        }
        return lines;
    }

    /**
     * 앵커 줄의 인덱스를 찾는다. <b>뒤에서부터</b> 찾는다 — 앞부분의 {@code Exception}은 클래스
     * 이름처럼 무해한 등장일 수 있고, 빌드를 죽인 것은 마지막에 터진 쪽일 가능성이 높다.
     *
     * @return 앵커 줄 인덱스. 어느 단에서도 못 찾으면 {@code -1}
     */
    private static int findAnchor(List<String> lines) {
        int primary = lastIndexContaining(lines, PRIMARY_ANCHORS);
        return primary >= 0 ? primary : lastIndexContaining(lines, SECONDARY_ANCHORS);
    }

    private static int lastIndexContaining(List<String> lines, List<String> anchors) {
        for (int index = lines.size() - 1; index >= 0; index--) {
            String line = lines.get(index);
            for (String anchor : anchors) {
                if (line.contains(anchor)) {
                    return index;
                }
            }
        }
        return -1;
    }

    /**
     * 추출 결과가 상한을 넘으면 앞쪽 줄을 버려 맞춘다. 앵커 줄과 그 아래 스택트레이스가 원인이므로
     * 앞의 맥락보다 뒤를 지킨다.
     *
     * @return 한 줄이라도 버렸으면 {@code true}
     */
    private static boolean capToBudget(List<String> selected) {
        boolean truncated = false;
        while (selected.size() > 1 && utf8Length(String.join("\n", selected)) > MAX_DISPATCH_BYTES) {
            selected.remove(0);
            truncated = true;
        }
        return truncated;
    }

    // Why: 문자 수로 세면 안 된다. 한글은 UTF-8에서 3바이트라 상한을 크게 넘길 수 있다.
    private static int utf8Length(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }

    private static int countLines(String text) {
        if (text.isEmpty()) {
            return 0;
        }
        return (int) text.lines().count();
    }
}
