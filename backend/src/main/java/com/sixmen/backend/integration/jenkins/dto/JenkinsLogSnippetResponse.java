package com.sixmen.backend.integration.jenkins.dto;

import com.sixmen.backend.integration.jenkins.service.JenkinsLogSnippet;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * AI에 보낼 로그 미리보기. <b>이 응답을 받는 것만으로는 아무것도 전송되지 않는다.</b>
 *
 * <p>화면은 {@code logSnippet}을 그대로 보여주고 "정말 이 문장을 전송하겠습니까"를 묻는다. 우리가
 * 로그에서 사람 이름이나 비밀값을 지워 주지는 않으므로, <b>사용자가 눈으로 확인하는 것이 안전판이다</b>
 * (실사용 로그 7건 스캔에서 토큰·PAT 형태는 0건이었으나 확인 자체를 대체하지는 않는다).
 *
 * @param logSnippet 전송될 본문. 전송 시 이 값과 같은 규칙으로 다시 고른다
 * @param lineCount  {@code logSnippet}의 줄 수. 전문이면 수백 줄이 될 수 있다
 * @param mode       {@code FULL}이면 콘솔 로그 전문이다(정상). {@code ANCHORED}·{@code TAIL}은
 *                   전문이 상한을 넘어 좁힌 것이고, {@code TAIL}은 에러 지점을 못 찾은 경우라
 *                   원인이 안 담겼을 수 있다
 * @param truncated  크기 상한에 걸려 일부를 버렸으면 {@code true}
 */
public record JenkinsLogSnippetResponse(
        String jobName,
        int buildNumber,
        String logSnippet,
        int lineCount,
        @Schema(description = "FULL(전문) / ANCHORED(에러 지점 기준) / TAIL(꼬리만) / EMPTY")
        JenkinsLogSnippet.Mode mode,
        @Schema(description = "크기 상한에 걸려 일부를 버렸는지")
        boolean truncated
) {

    public static JenkinsLogSnippetResponse from(String jobName, int buildNumber,
                                                 JenkinsLogSnippet snippet) {
        return new JenkinsLogSnippetResponse(jobName, buildNumber, snippet.text(),
                snippet.lineCount(), snippet.mode(), snippet.truncated());
    }
}
