package com.sixmen.backend.integration.jenkins.dto;

import com.sixmen.backend.integration.jenkins.client.JenkinsBuild;
import com.sixmen.backend.integration.jenkins.client.JenkinsBuild.ChangeItem;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * job의 최근 빌드 목록. 드롭다운 2단(job 호버)이 쓴다.
 *
 * <p>한 건을 고르면 {@code jobName}과 {@code buildNumber}로 상세를 조회한다. 상세만 필요한 값
 * (커밋 메시지·브랜치·로그 URL)은 여기에 담지 않는다 — 호버는 자주 일어난다.
 *
 * @param builds 최신순. 개수는 고정이며 진행 중인 빌드도 한 자리를 차지한다
 */
public record JenkinsBuildHistoryResponse(String jobName, List<Build> builds) {

    /** @param fetched Jenkins가 준 최신순 빌드 목록 */
    public static JenkinsBuildHistoryResponse from(String jobName, List<JenkinsBuild> fetched) {
        List<Build> builds = new ArrayList<>(fetched.size());
        for (int index = 0; index < fetched.size(); index++) {
            builds.add(Build.of(fetched.get(index), changeAt(fetched, index)));
        }
        return new JenkinsBuildHistoryResponse(jobName, builds);
    }

    /**
     * 목록의 {@code index}번 빌드에 해당하는 커밋 정보. 비어 있으면 같은 커밋을 빌드한 항목을
     * <b>연속으로</b> 따라간다.
     *
     * <p>Why: 같은 커밋을 세 번 이상 재빌드하면 두 번째부터 전부 빈다. 한 칸만 보면 그 두 번째도
     * 비어 있어 거기서 멈추고, 재빌드가 잦은 job은 사람 칸이 계속 공백이 된다. {@code SHA1}이
     * 이어지는 동안은 같은 커밋이므로 따라가도 거짓이 아니다.
     *
     * <p>목록이 최신순이라 "직전 빌드"는 다음 항목이다. 추가 왕복은 없다 — 이미 받아 둔 배열이다.
     */
    private static ChangeItem changeAt(List<JenkinsBuild> builds, int index) {
        for (int at = index; at < builds.size(); at++) {
            ChangeItem own = builds.get(at).latestChange();
            if (own != null) {
                return own;
            }
            if (at + 1 >= builds.size()) {
                return null;   // 조회 범위 밖이다
            }
            String revision = builds.get(at).builtRevision();
            if (revision == null || !revision.equals(builds.get(at + 1).builtRevision())) {
                return null;   // 다른 커밋이므로 따라가면 거짓이 된다
            }
        }
        return null;
    }

    /**
     * @param result       Jenkins 결과 문자열 그대로(ADR-0014 결정 5). <b>진행 중이면 {@code null}</b>
     * @param building     진행 중인지. {@code result}가 비는 이유를 구분한다
     * @param timestamp    빌드 시작 시각
     * @param commitAuthor 커밋 작성자. <b>유발자가 아니다</b> — Jenkins REST는 유발자를 주지 않는다
     */
    public record Build(
            int buildNumber,
            @Schema(description = "SUCCESS / FAILURE / UNSTABLE / ABORTED / NOT_BUILT. 진행 중이면 null")
            String result,
            boolean building,
            Instant timestamp,
            @Schema(description = "커밋 작성자. 알 수 없으면 null") String commitAuthor
    ) {

        static Build of(JenkinsBuild build, ChangeItem change) {
            return new Build(
                    build.number(),
                    build.result(),
                    build.inProgress(),
                    Instant.ofEpochMilli(build.timestamp()),
                    change == null ? null : change.authorNameOrNull());
        }
    }
}
