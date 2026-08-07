package com.sixmen.backend.integration.jenkins.client;

import java.nio.charset.StandardCharsets;

/**
 * job fullName을 Jenkins URL 경로로 바꾼다.
 *
 * <p>우리가 저장하고 주고받는 job 식별자는 fullName(<code>my-folder/be-ci</code>)인데 Jenkins의
 * URL 경로는 <code>job/my-folder/job/be-ci/</code>다. <b>단순 {@code /} → {@code /job/} 치환은
 * 틀렸다</b> — 세그먼트마다 인코딩이 따로 필요하다.
 *
 * <p>역방향(경로 → fullName)은 웹훅 수신 쪽이 따로 갖고 있다.
 */
public final class JenkinsJobPath {

    /**
     * Jenkins {@code hudson.Util.rawEncode}가 인코딩하지 않는 문자(영숫자 제외).
     *
     * <p><b>Why: {@code URLEncoder}를 쓸 수 없다.</b> 실측으로 {@code 0x20}~{@code 0x7E} 전 구간을
     * 훑어 확정한 집합이며, 표준 인코더와 세 군데가 어긋난다.
     *
     * <ul>
     *   <li>{@code +}를 인코딩하지 않는다 — {@code URLEncoder}는 {@code %2B}로 바꾼다.
     *       멀티브랜치 브랜치 {@code plus+br}이 여기 걸린다</li>
     *   <li>공백을 {@code %20}으로 바꾼다 — {@code URLEncoder}는 {@code +}로 바꾼다</li>
     *   <li>{@code ~}를 {@code %7E}로 인코딩한다 — {@code URLEncoder}는 그대로 둔다</li>
     * </ul>
     */
    private static final String UNRESERVED = "!$&'()*+,-.=@_";

    private JenkinsJobPath() {
    }

    /**
     * fullName을 {@code job/.../job/.../} 형태의 상대 경로로 바꾼다. 항상 {@code /}로 끝나므로
     * 뒤에 {@code build}, {@code api/json} 등을 그대로 이어붙이면 된다.
     *
     * <p>멀티브랜치 브랜치 job은 이름 자체에 이미 인코딩이 들어 있어({@code feature%2Ffoo})
     * 경로에서는 한 번 더 인코딩된다({@code feature%252Ffoo}). 세그먼트별로 인코딩하면 이 이중
     * 인코딩이 저절로 맞는다.
     *
     * @param jobFullName Jenkins job fullName. 폴더 안이면 {@code folder/job} 형태
     */
    public static String of(String jobFullName) {
        StringBuilder path = new StringBuilder();
        for (String segment : jobFullName.split("/")) {
            path.append("job/").append(encodeSegment(segment)).append('/');
        }
        return path.toString();
    }

    /**
     * 세그먼트 하나를 UTF-8 바이트 단위로 퍼센트 인코딩한다.
     *
     * <p>바이트 단위로 도는 이유는 비ASCII 때문이다. 한글 job 이름은 {@code checkGoodName}을
     * 통과하며({@code 한글잡} → {@code %ED%95%9C%EA%B8%80%EC%9E%A1}) Jenkins도 UTF-8 바이트를
     * 하나씩 인코딩한다.
     */
    private static String encodeSegment(String segment) {
        StringBuilder encoded = new StringBuilder();
        for (byte raw : segment.getBytes(StandardCharsets.UTF_8)) {
            int b = raw & 0xFF;
            if (isAlphanumeric(b) || (b < 0x80 && UNRESERVED.indexOf(b) >= 0)) {
                encoded.append((char) b);
            } else {
                encoded.append(String.format("%%%02X", b));
            }
        }
        return encoded.toString();
    }

    private static boolean isAlphanumeric(int b) {
        return (b >= '0' && b <= '9') || (b >= 'A' && b <= 'Z') || (b >= 'a' && b <= 'z');
    }
}
