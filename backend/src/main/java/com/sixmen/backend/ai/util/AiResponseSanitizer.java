package com.sixmen.backend.ai.util;

import java.util.regex.Pattern;

/**
 * GMS 응답에 섞여 나오는 마크다운 코드펜스({@code ```json ... ```})와 앞뒤 공백을 제거한다.
 *
 * @see <a href="../docs/AI_RESPONSE_SANITIZATION_SPEC.md">AI_RESPONSE_SANITIZATION_SPEC.md</a>
 */
public final class AiResponseSanitizer {

    private static final Pattern CODE_FENCE_START = Pattern.compile("^```(?:json)?\\s*", Pattern.CASE_INSENSITIVE);
    private static final Pattern CODE_FENCE_END = Pattern.compile("```\\s*$");

    private AiResponseSanitizer() {
    }

    public static String sanitize(String raw) {
        if (raw == null) {
            return "";
        }
        String result = raw.strip();
        result = CODE_FENCE_START.matcher(result).replaceFirst("");
        result = CODE_FENCE_END.matcher(result).replaceFirst("");
        return result.strip();
    }
}
