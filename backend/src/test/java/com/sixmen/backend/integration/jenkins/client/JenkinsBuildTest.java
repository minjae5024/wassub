package com.sixmen.backend.integration.jenkins.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.sixmen.backend.integration.jenkins.client.JenkinsBuild.Action;
import com.sixmen.backend.integration.jenkins.client.JenkinsBuild.Author;
import com.sixmen.backend.integration.jenkins.client.JenkinsBuild.Branch;
import com.sixmen.backend.integration.jenkins.client.JenkinsBuild.Cause;
import com.sixmen.backend.integration.jenkins.client.JenkinsBuild.ChangeItem;
import com.sixmen.backend.integration.jenkins.client.JenkinsBuild.ChangeSet;
import com.sixmen.backend.integration.jenkins.client.JenkinsBuild.Revision;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

/**
 * 빌드 조회 응답 매핑과 변경집합 판정.
 *
 * <p>JSON은 팀 Jenkins 실측 응답을 그대로 옮긴 것이다. {@code RestClient}의 본문 변환기와 같은
 * Jackson 3 {@link ObjectMapper}로 읽어 매핑이 실제 호출 경로와 어긋나지 않게 한다.
 */
class JenkinsBuildTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    // ── 응답 매핑 ──────────────────────────────────────────────────────────────

    @DisplayName("GitLab MR 빌드 응답에서 원인·리비전·변경집합을 모두 읽는다")
    @Test
    void deserialize_mergeRequestBuild_readsCauseRevisionAndChangeSet() {
        // given — 팀 Jenkins 빌드 #183 실측 응답
        String json = """
                {
                  "number": 183,
                  "result": "SUCCESS",
                  "building": false,
                  "timestamp": 1785822834389,
                  "duration": 621,
                  "url": "http://localhost:8088/job/be-ci/183/",
                  "actions": [
                    {"_class": "hudson.model.CauseAction", "causes": [
                      {"_class": "com.dabsquared.gitlabjenkins.cause.GitLabWebHookCause",
                       "shortDescription": "Triggered by GitLab Merge Request #129: \
                s15-webmobile1-sub1/bugfix/S15P11A502-186-sse-fix => develop"}]},
                    {"_class": "hudson.model.ParametersAction"},
                    {"_class": "hudson.plugins.git.util.BuildData",
                     "lastBuiltRevision": {"branch": [
                       {"SHA1": "8110b2c6f7b3a92977ed76b53412b6b2cf7424d0", "name": "origin/develop"}]},
                     "remoteUrls": ["https://lab.ssafy.com/s15-webmobile1-sub1/s15p11a502.git"]}
                  ],
                  "changeSets": [
                    {"_class": "hudson.plugins.git.GitChangeSetList", "items": [
                      {"_class": "hudson.plugins.git.GitChangeSet",
                       "commitId": "0a8b67c3ee298d3f6f1b9edb20ef6d85e2f0db80",
                       "author": {"fullName": "minjae5024"},
                       "msg": "[S15P11A502-186] 웹훅 연결 문제 해결"}]}
                  ]
                }
                """;

        // when
        JenkinsBuild build = objectMapper.readValue(json, JenkinsBuild.class);

        // then
        assertThat(build.number()).isEqualTo(183);
        assertThat(build.result()).isEqualTo("SUCCESS");
        assertThat(build.inProgress()).isFalse();
        assertThat(build.duration()).isEqualTo(621L);
        assertThat(build.builtRevision()).isEqualTo("8110b2c6f7b3a92977ed76b53412b6b2cf7424d0");
        assertThat(build.builtBranchName()).isEqualTo("origin/develop");
        assertThat(build.causes()).singleElement()
                .extracting(Cause::className)
                .isEqualTo("com.dabsquared.gitlabjenkins.cause.GitLabWebHookCause");
        assertThat(build.latestChange().commitId())
                .isEqualTo("0a8b67c3ee298d3f6f1b9edb20ef6d85e2f0db80");
        assertThat(build.latestChange().authorNameOrNull()).isEqualTo("minjae5024");
        assertThat(build.latestChange().msg()).isEqualTo("[S15P11A502-186] 웹훅 연결 문제 해결");
    }

    @DisplayName("Freestyle 빌드의 단수형 changeSet에서도 커밋을 읽는다")
    @Test
    void deserialize_freestyleBuild_readsSingularChangeSetKey() {
        // given — 로컬 Jenkins 실측. AbstractBuild는 changeSets(복수)가 아니라 changeSet(단수)를
        // 쓴다. 복수형만 보면 Freestyle job의 커밋 정보가 통째로 비어 버린다
        String json = """
                {
                  "_class": "hudson.model.FreeStyleBuild",
                  "number": 2, "result": "SUCCESS", "timestamp": 1785901241429,
                  "changeSet": {"_class": "hudson.plugins.git.GitChangeSetList", "items": [
                    {"commitId": "725b23bd8ee8fb224d99b346c337c64b12486fdb",
                     "timestamp": 1785901241000, "author": {"fullName": "developersmminwoo"},
                     "msg": "[S15P11A502-188] previousBuild 세그먼트로 직전 빌드 조회"},
                    {"commitId": "7624d207d217a36a73587e02dd1939aeab5515d6",
                     "timestamp": 1785901241000, "author": {"fullName": "developersmminwoo"},
                     "msg": "test: [S15P11A502-188] 실측값을 테스트 케이스로 추가"}]}
                }
                """;

        // when
        JenkinsBuild build = objectMapper.readValue(json, JenkinsBuild.class);

        // then — timestamp가 같으면 뒤에 온 것을 택한다
        assertThat(build.changeSets()).isNull();
        assertThat(build.latestChange().commitId())
                .isEqualTo("7624d207d217a36a73587e02dd1939aeab5515d6");
        assertThat(build.latestChange().authorNameOrNull()).isEqualTo("developersmminwoo");
    }

    @DisplayName("진행 중인 빌드는 result가 없고 building이 true다")
    @Test
    void deserialize_runningBuild_hasNullResult() {
        // given
        String json = """
                {"number": 9, "result": null, "building": true, "timestamp": 1785831919581,
                 "duration": 0, "actions": [], "changeSets": []}
                """;

        // when
        JenkinsBuild build = objectMapper.readValue(json, JenkinsBuild.class);

        // then
        assertThat(build.result()).isNull();
        assertThat(build.inProgress()).isTrue();
    }

    @DisplayName("tree 질의가 요청하지 않은 필드가 없어도 매핑이 깨지지 않는다")
    @Test
    void deserialize_leanTreeResponse_mapsWithoutRequestedFields() {
        // given — 이력 목록 질의는 duration·url을, previousBuild는 building·timestamp를 요청하지
        // 않는다. 원시 타입으로 받으면 Jackson 3가 여기서 예외를 던진다
        String json = """
                {"number": 6, "result": "SUCCESS", "timestamp": 1785822834389,
                 "actions": [{"_class": "hudson.model.CauseAction"}], "changeSets": []}
                """;

        // when
        JenkinsBuild build = objectMapper.readValue(json, JenkinsBuild.class);

        // then
        assertThat(build.url()).isNull();
        assertThat(build.duration()).isNull();
        assertThat(build.inProgress()).isFalse();
        assertThat(build.causes()).isEmpty();
        assertThat(build.builtRevision()).isNull();
        assertThat(build.latestChange()).isNull();
    }

    // ── 변경집합 판정 ──────────────────────────────────────────────────────────

    @DisplayName("한 번에 여러 커밋이 오면 가장 최근 커밋을 쓴다")
    @Test
    void latestChange_multipleCommits_picksNewestByTimestamp() {
        // given — 배열 순서가 시간순이라는 보장이 없어 timestamp로 고른다
        JenkinsBuild build = buildWith("sha-1", List.of(
                change("cfe3df4c", 2_000L), change("b37526db", 1_000L)));

        // when & then
        assertThat(build.latestChange().commitId()).isEqualTo("cfe3df4c");
    }

    @DisplayName("변경집합이 비면 SHA1이 같은 직전 빌드의 커밋을 쓴다")
    @Test
    void effectiveChange_emptyChangeSet_fallsBackToPreviousBuildWithSameRevision() {
        // given — 같은 커밋을 두 번 빌드하면 번호가 큰 쪽이 빈다(실측: #184와 #183의 SHA1이 같다)
        JenkinsBuild previous = buildWith("9197c605", List.of(change("ea3235e1", 1_000L)));
        JenkinsBuild empty = buildWith("9197c605", List.of());

        // when
        ChangeItem change = empty.effectiveChange(previous);

        // then
        assertThat(change.commitId()).isEqualTo("ea3235e1");
    }

    @DisplayName("직전 빌드의 SHA1이 다르면 커밋 정보를 가져오지 않는다")
    @Test
    void effectiveChange_previousBuildHasDifferentRevision_returnsNull() {
        // given — 다른 커밋이므로 가져오면 거짓이 된다
        JenkinsBuild previous = buildWith("8110b2c6", List.of(change("0a8b67c3", 1_000L)));
        JenkinsBuild empty = buildWith("9197c605", List.of());

        // when & then
        assertThat(empty.effectiveChange(previous)).isNull();
    }

    @DisplayName("직전 빌드가 조회 범위 밖이면 커밋 정보가 없다")
    @Test
    void effectiveChange_withoutPreviousBuild_returnsNull() {
        // given
        JenkinsBuild empty = buildWith("9197c605", List.of());

        // when & then
        assertThat(empty.effectiveChange(null)).isNull();
    }

    @DisplayName("자기 변경집합이 있으면 직전 빌드를 보지 않는다")
    @Test
    void effectiveChange_ownChangeSetPresent_ignoresPreviousBuild() {
        // given
        JenkinsBuild previous = buildWith("9197c605", List.of(change("ea3235e1", 1_000L)));
        JenkinsBuild own = buildWith("9197c605", List.of(change("5f45a600", 2_000L)));

        // when & then
        assertThat(own.effectiveChange(previous).commitId()).isEqualTo("5f45a600");
    }

    @DisplayName("빌드된 리비전을 모르면 직전 빌드를 따라가지 않는다")
    @Test
    void effectiveChange_withoutBuiltRevision_returnsNull() {
        // given — 멀티브랜치는 BuildData를 쓰지 않아 SHA1이 없다. 같은 커밋인지 판정할 수 없다
        JenkinsBuild previous = buildWith("9197c605", List.of(change("ea3235e1", 1_000L)));
        JenkinsBuild empty = buildWith(null, List.of());

        // when & then
        assertThat(empty.effectiveChange(previous)).isNull();
    }

    // ── 픽스처 ────────────────────────────────────────────────────────────────

    private JenkinsBuild buildWith(String sha1, List<ChangeItem> items) {
        List<Action> actions = sha1 == null
                ? List.of(new Action(null, null))
                : List.of(new Action(null, new Revision(List.of(new Branch(sha1, "origin/develop")))));
        return new JenkinsBuild(1, "SUCCESS", false, 1L, 1L, "job/be-ci/1/",
                actions, List.of(new ChangeSet(items)), null);
    }

    private ChangeItem change(String commitId, long timestamp) {
        return new ChangeItem(commitId, "메시지", timestamp, new Author("minjae5024"));
    }
}
