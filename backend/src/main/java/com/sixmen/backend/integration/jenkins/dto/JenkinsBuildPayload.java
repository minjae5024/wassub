package com.sixmen.backend.integration.jenkins.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Jenkins Notification 플러그인이 빌드 종료 시 보내는 페이로드.
 *
 * <p>플러그인이 보내는 필드 중 우리가 쓰는 것만 매핑한다. 나머지({@code display_name},
 * {@code queue_id}, {@code timestamp}, {@code duration}, {@code scm}, {@code notes},
 * {@code artifacts})는 무시한다.
 *
 * <p><b>{@code build.full_url}은 의도적으로 매핑하지 않는다.</b> Jenkins가 자기 설정값을 넣기
 * 때문에 실측에서 {@code http://localhost:8088/...}로 도착했다. 딥링크는 우리가 저장한
 * {@code jenkins_url}과 상대 경로 {@code build.url}로 조립한다(ADR-0010 결정 10).
 *
 * <p><b>{@code name}도 매핑하지 않는다.</b> 실측 결과 폴더 안의 job이면 폴더 경로가 빠진
 * leaf 이름만 온다({@code sixmen-probe-job}). job 식별에는 폴더 경로가 살아 있는 최상위
 * {@code url}을 쓴다(ADR-0014 결정 1).
 *
 * @param url   job의 상대 경로. 예: {@code job/my-folder/job/be-ci/}
 * @param build 빌드 단위 정보
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record JenkinsBuildPayload(String url, Build build) {

    /** 우리가 처리하는 유일한 phase. 나머지는 수신 즉시 버린다(ADR-0010 결정 4). */
    private static final String PHASE_FINALIZED = "FINALIZED";

    private static final String JOB_PATH_PREFIX = "job/";
    private static final String JOB_PATH_SEPARATOR = "/job/";

    /**
     * @param number 빌드 번호
     * @param phase  {@code QUEUED} | {@code STARTED} | {@code COMPLETED} | {@code FINALIZED}
     * @param status {@code SUCCESS} | {@code FAILURE} | {@code UNSTABLE} | {@code NOT_BUILT} | {@code ABORTED}.
     *               대문자 그대로 다룬다 — 소문자로 매핑하면 표현할 수 없는 값이 생긴다
     * @param url    빌드의 상대 경로. 예: {@code job/my-folder/job/be-ci/42/}
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Build(Integer number, String phase, String status, String url) {
    }

    public boolean isFinalized() {
        return build != null && PHASE_FINALIZED.equals(build.phase());
    }

    /**
     * job의 상대 경로를 Jenkins full name으로 되돌린다.
     * {@code job/my-folder/job/be-ci/} → {@code my-folder/be-ci}
     *
     * <p>Jenkins job 이름에는 {@code /}가 들어갈 수 없고 폴더 중첩만 {@code /job/}으로 표현되므로
     * 이 역변환은 일대일이다. 결과는 {@code Job.getFullName()}과 같다 — 주입 기록이 쓰는 키와
     * 같은 값이라 나중에 조인할 수 있다(ADR-0014 결정 1).
     *
     * <p><b>경로 세그먼트는 한 번 더 인코딩돼 있어 디코딩해야 한다.</b> 멀티브랜치 브랜치 job은
     * 이름 자체에 인코딩이 들어간다 — 브랜치 {@code feature/foo}의 job 이름은
     * {@code feature%2Ffoo}이고 경로에는 {@code feature%252Ffoo}로 실린다. 디코딩하지 않으면
     * 주입 기록의 키와 어긋나 조인이 깨진다(2026-08-04 실측).
     *
     * @return job full name. 경로가 없으면 {@code null}
     */
    public String jobFullName() {
        if (url == null || url.isBlank()) {
            return null;
        }
        String path = url.startsWith(JOB_PATH_PREFIX) ? url.substring(JOB_PATH_PREFIX.length()) : url;
        if (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        if (path.isEmpty()) {
            return null;
        }
        return Arrays.stream(path.split(JOB_PATH_SEPARATOR))
                .map(JenkinsBuildPayload::decodeSegment)
                .collect(Collectors.joining("/"));
    }

    /**
     * 경로 세그먼트의 퍼센트 인코딩만 되돌린다.
     *
     * <p>Why: {@link URLDecoder}는 {@code +}를 공백으로 바꾸는데 Jenkins는 {@code +}를
     * 인코딩하지 않는다(실측: 브랜치 {@code plus+br}의 경로가 {@code job/.../job/plus+br/}).
     * 그대로 쓰면 {@code plus+br}이 {@code plus br}이 된다. {@code +}를 먼저 퍼센트 표기로
     * 바꿔 리터럴로 남긴다.
     */
    private static String decodeSegment(String segment) {
        return URLDecoder.decode(segment.replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    /** 저장·발행에 필요한 값이 모두 있는가. 하나라도 없으면 이 이벤트로는 아무것도 할 수 없다. */
    public boolean isComplete() {
        return jobFullName() != null
                && build != null
                && build.number() != null
                && build.status() != null
                && build.url() != null;
    }
}
