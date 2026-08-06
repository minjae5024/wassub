package com.sixmen.backend.integration.jenkins.dto;

import com.sixmen.backend.ai.buildlog.dto.BuildLogAnalysisResponse;
import com.sixmen.backend.integration.jenkins.client.JenkinsBuild.Cause;
import com.sixmen.backend.integration.jenkins.client.JenkinsBuild.ChangeItem;
import com.sixmen.backend.integration.jenkins.client.JenkinsBuild;
import io.swagger.v3.oas.annotations.media.Schema;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 빌드 한 건의 상세. 드롭다운 3단(빌드 클릭)의 카드가 쓴다.
 *
 * <p><b>대부분의 필드가 {@code null}일 수 있다.</b> Jenkins가 무엇을 주는지는 job 종류와 트리거
 * 방식에 따라 다르다 — 화면은 "정보 없음"을 정상 상태로 다뤄야 한다.
 *
 * <p><b>{@code aiAnalysis}는 소비 지점이 생겨서 들어왔다</b>(ADR-0018). ADR-0017 결정 9는 AI 파트가
 * 미구현이라 이 필드를 두지 않기로 했는데, 이제 사용자가 분석 버튼을 눌러 결과를 이 카드에서 본다.
 * <b>아직 아무도 요청하지 않은 빌드에서는 {@code null}이다</b> — "분석 안 함"과 "분석 중"을
 * 구분해야 하므로 그 둘을 같은 값으로 표현하지 않는다.
 */
public record JenkinsBuildDetailResponse(
        String jobName,
        int buildNumber,
        @Schema(description = "SUCCESS / FAILURE / UNSTABLE / ABORTED / NOT_BUILT. 진행 중이면 null")
        String result,
        boolean building,
        Instant timestamp,
        @Schema(description = "소요 시간(ms). 진행 중이면 null") Long durationMs,
        TriggerType triggerType,
        @Schema(description = "MR로 인한 빌드일 때의 소스 브랜치. 그 외에는 null") String sourceBranch,
        @Schema(description = "타겟 브랜치. 알 수 없으면 null") String targetBranch,
        @Schema(description = "커밋 해시. 알 수 없으면 null") String commitHash,
        @Schema(description = "커밋 메시지. 알 수 없으면 null") String commitMessage,
        @Schema(description = "커밋 작성자. 유발자가 아니다. 알 수 없으면 null") String commitAuthor,
        String logUrl,
        @Schema(description = "AI 로그 분석의 상태와 결과. 아직 요청하지 않은 빌드면 null")
        BuildLogAnalysisResponse aiAnalysis
) {

    /**
     * GitLab MR 빌드의 원인 문장에서 소스·타겟 브랜치를 뽑는 패턴.
     *
     * <p>실측 문장:
     * {@code "Triggered by GitLab Merge Request #129: s15-webmobile1-sub1/bugfix/x => develop"}
     *
     * <p><b>구조화된 필드가 없어 문자열을 깬다.</b> 플러그인이 문구를 바꾸면 매칭이 실패하는데,
     * 그때는 브랜치를 {@code null}로 흘린다 — 브랜치 하나 때문에 상세 조회 전체가 실패하면 안 된다.
     */
    private static final Pattern MERGE_REQUEST_BRANCHES = Pattern.compile("#\\d+: (.+) => (.+)");
    /**
     * Jenkins가 브랜치 이름에 붙여 주는 접두사. <b>형태가 두 가지로 관측됐다</b> —
     * GitLab 웹훅 빌드는 {@code origin/develop}, branch specifier로 지정한 job은
     * {@code refs/remotes/origin/main}이다. 긴 것부터 벗긴다.
     *
     * <p>remote 이름이 {@code origin}이 아니면 그 부분은 남는다({@code upstream/main}). 확인한
     * 형태만 다루고 나머지는 가공하지 않는다 — 검증 안 된 가공은 안 하는 것보다 나쁘다.
     */
    private static final List<String> BRANCH_PREFIXES = List.of("refs/remotes/origin/", "origin/");

    /**
     * @param jenkinsUrl 우리가 연동 때 저장한 Jenkins 주소. 로그 URL 조립에 쓴다
     * @param previous   직전 빌드. 이 빌드의 변경집합이 비었을 때만 조회한다. 없으면 {@code null}
     * @param aiAnalysis AI 로그 분석 상태. 아무도 요청하지 않았으면 {@code null}
     */
    public static JenkinsBuildDetailResponse from(
            String jobName, String jenkinsUrl, JenkinsBuild build, JenkinsBuild previous,
            BuildLogAnalysisResponse aiAnalysis) {
        ChangeItem change = build.effectiveChange(previous);
        Matcher mergeRequest = mergeRequestBranches(build);
        return new JenkinsBuildDetailResponse(
                jobName,
                build.number(),
                build.result(),
                build.inProgress(),
                Instant.ofEpochMilli(build.timestamp()),
                // Why: 진행 중인 빌드의 duration은 0으로 온다. 그대로 내보내면 "0ms에 끝났다"로
                // 읽히므로 비운다.
                build.inProgress() ? null : build.duration(),
                TriggerType.from(build.causes()),
                mergeRequest == null ? null : mergeRequest.group(1),
                mergeRequest == null ? builtBranch(build) : mergeRequest.group(2),
                change == null ? null : change.commitId(),
                change == null ? null : change.msg(),
                change == null ? null : change.authorNameOrNull(),
                logUrl(jenkinsUrl, build.url()),
                aiAnalysis);
    }

    /**
     * MR 원인 문장을 찾아 매칭 결과를 돌려준다. MR 빌드가 아니거나 문장이 다르면 {@code null}이다.
     *
     * <p>같은 원인이 두 번 들어오는 빌드를 봤다(실측). 내용이 같으므로 먼저 맞는 것을 쓴다.
     */
    private static Matcher mergeRequestBranches(JenkinsBuild build) {
        for (Cause cause : build.causes()) {
            if (cause.shortDescription() == null) {
                continue;
            }
            Matcher matcher = MERGE_REQUEST_BRANCHES.matcher(cause.shortDescription());
            if (matcher.find()) {
                return matcher;
            }
        }
        return null;
    }

    /**
     * 푸시로 인한 빌드의 타겟 브랜치. remote 접두사만 떼고 그대로 준다.
     *
     * <p>멀티브랜치 job은 이 값이 없다 — {@code BuildData}를 쓰지 않으므로 {@code null}이다.
     */
    private static String builtBranch(JenkinsBuild build) {
        String name = build.builtBranchName();
        if (name == null) {
            return null;
        }
        for (String prefix : BRANCH_PREFIXES) {
            if (name.startsWith(prefix)) {
                return name.substring(prefix.length());
            }
        }
        return name;
    }

    /**
     * 콘솔 로그 페이지 URL을 조립한다.
     *
     * <p><b>Jenkins가 준 절대 URL을 그대로 쓰지 않는다</b>(ADR-0014 결정 7). REST의
     * {@code builds[].url}은 웹훅 {@code full_url}과 같은 Jenkins 자기 설정값을 호스트로 담아
     * {@code http://localhost:8088/...}로 올 수 있다. 경로만 떼어 우리가 검증한 주소에 붙인다.
     *
     * <p><b>{@link URI#getPath()}를 쓰면 안 된다 — 퍼센트 이스케이프를 디코딩한다.</b> 실측한
     * {@code url}에는 인코딩된 세그먼트가 실려 온다({@code job/fold%20er~%7B%7D/...},
     * 멀티브랜치는 {@code feature%252Ffoo}). 디코딩하면 공백·중괄호가 날것으로 남아 링크가 깨지고,
     * 멀티브랜치의 이중 인코딩도 한 겹 벗겨져 404가 된다(ADR-0015).
     */
    private static String logUrl(String jenkinsUrl, String buildUrl) {
        String path = URI.create(buildUrl).getRawPath();
        String relative = path.startsWith("/") ? path.substring(1) : path;
        String normalized = relative.endsWith("/") ? relative : relative + "/";
        return jenkinsUrl + "/" + normalized + "console";
    }

    /**
     * 빌드를 일으킨 것이 무엇인지.
     *
     * <p>Jenkins의 원인 클래스는 플러그인이 늘리는 열린 집합이므로 FQCN을 그대로 내보내지 않는다
     * ({@code ParameterType}과 같은 방식, ADR-0016 결정 6).
     *
     * <p><b>{@code USER}가 사람을 특정하지는 않는다.</b> 우리 API로 트리거한 빌드는 워크스페이스
     * 공용 자격증명 계정으로 기록되므로 팀원 누가 눌렀는지 Jenkins는 모른다.
     */
    @Schema(description = "빌드를 일으킨 원인. 우리가 확인하지 않은 종류는 OTHER다")
    public enum TriggerType {

        /** 사람이 Jenkins에서 눌렀거나 우리 API로 트리거했다. */
        USER,
        /** GitLab 웹훅(MR·푸시)이 걸었다. */
        WEBHOOK,
        /** 사람이 아니라 Jenkins가 걸었다. 멀티브랜치 브랜치 인덱싱이 여기다. */
        SYSTEM,
        /** 우리가 클래스를 확인하지 않은 종류. SCM 폴링·업스트림 트리거가 여기로 온다. */
        OTHER;

        /** 실측으로 확인한 원인 클래스만 매핑한다. */
        private static final Map<String, TriggerType> KNOWN_CAUSES = Map.of(
                "hudson.model.Cause$UserIdCause", USER,
                "com.dabsquared.gitlabjenkins.cause.GitLabWebHookCause", WEBHOOK,
                "jenkins.branch.BranchIndexingCause", SYSTEM);

        /**
         * 원인이 여럿이면 먼저 알아보는 것을 쓴다. 하나도 못 알아보면 {@code OTHER}다.
         *
         * <p>같은 원인이 두 번 실려 오는 빌드를 봤다(실측). 내용이 같으므로 먼저 맞는 것을 쓴다.
         */
        static TriggerType from(List<Cause> causes) {
            for (Cause cause : causes) {
                TriggerType known = KNOWN_CAUSES.get(cause.className());
                if (known != null) {
                    return known;
                }
            }
            return OTHER;
        }
    }
}
