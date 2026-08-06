package com.sixmen.backend.integration.jenkins.service;

/**
 * AI에 보낼 로그. {@link JenkinsLogExtractor}가 만든다.
 *
 * <p>미리보기 응답과 AI 전송 요청이 <b>같은 값</b>을 쓴다 — 사용자가 동의 화면에서 본 문장과
 * 실제로 전송되는 문장이 갈리면 동의가 의미를 잃는다.
 *
 * @param text      전송할 로그 본문
 * @param lineCount {@code text}의 줄 수
 * @param mode      본문을 어떻게 고른 것인지. 화면이 사용자에게 알려야 한다
 * @param truncated 크기 상한에 걸려 일부를 버렸으면 {@code true}
 */
public record JenkinsLogSnippet(String text, int lineCount, Mode mode, boolean truncated) {

    /** 보낼 것이 없으면 분석을 시작하지 않는다 — 빈 로그로 분석을 걸면 AI가 엉뚱한 답을 낸다. */
    public boolean isEmpty() {
        return text.isBlank();
    }

    /** 로그 본문을 고른 방식. */
    public enum Mode {

        /** 콘솔 로그 <b>전문</b>. 정상 경로다 — AI 파트가 전문을 받아 자기들이 처리한다. */
        FULL,
        /** 전문이 상한을 넘어 에러 앵커 기준으로 잘라낸 것. */
        ANCHORED,
        /** 전문이 상한을 넘었고 앵커도 못 찾아 꼬리만 잘라낸 것. <b>원인이 안 담겼을 수 있다.</b> */
        TAIL,
        /** 보낼 로그가 없다. */
        EMPTY
    }
}
