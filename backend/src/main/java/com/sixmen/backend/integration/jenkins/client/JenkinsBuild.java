package com.sixmen.backend.integration.jenkins.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.ArrayList;
import java.util.List;

/**
 * 빌드 조회 응답. 이력({@code {jobPath}api/json?tree=builds[...]})과
 * 상세({@code {jobPath}{number}/api/json?tree=...})가 같은 형태를 쓴다.
 *
 * <p>요청한 {@code tree}에 없는 필드는 오지 않으므로 <b>질의에 따라 일부가 비어 있다</b>.
 * 각 값을 언제 쓸 수 있는지는 {@link JenkinsClient}의 tree 질의 상수를 보라.
 *
 * <p><b>Why: 숫자·boolean을 원시 타입으로 받지 않는다.</b> RestClient의 본문 변환기는
 * Jackson 3인데, 필드가 없으면 {@code long}에 {@code null}을 넣을 수 없다며 예외를 던진다
 * (Jackson 2는 {@code 0}으로 채웠다). 이력 질의는 {@code duration}·{@code url}을 요청하지 않고
 * {@code previousBuild}는 {@code number}·SCM·변경집합만 요청하므로, 원시 타입으로 두면 정상
 * 응답에서 조회가 500이 된다.
 *
 * @param result        {@code hudson.model.Result} 값. <b>진행 중인 빌드는 {@code null}</b>
 * @param building      진행 중인지. {@code result}가 {@code null}인 이유를 구분한다
 * @param timestamp     빌드 시작 시각(epoch ms)
 * @param duration      소요 시간(ms). 진행 중이면 {@code 0}이다
 * @param url           빌드 페이지 <b>절대</b> URL. Jenkins 자기 설정값이 호스트로 들어온다
 *                      (ADR-0014 결정 7) — 경로만 떼어 쓴다
 * @param actions       빌드에 붙은 Action. 종류가 섞여 오므로 필요한 필드가 없는 항목이 대부분이다
 * @param changeSets 변경집합. <b>Pipeline({@code WorkflowRun})만 이 키를 쓴다.</b>
 *                   비어 있는 빌드가 절반가량 되고(실측) 빈 배열로도 {@code null}로도 온다
 * @param changeSet  변경집합. <b>Freestyle·Matrix·Maven({@code AbstractBuild})은 이 키를 쓴다</b> —
 *                   복수형이 아니라 단수형 객체다(실측). 둘 중 하나만 오므로 양쪽을 다 받는다
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record JenkinsBuild(
        int number,
        String result,
        Boolean building,
        Long timestamp,
        Long duration,
        String url,
        List<Action> actions,
        List<ChangeSet> changeSets,
        ChangeSet changeSet
) {

    /** 진행 중인 빌드인지. 필드를 요청하지 않았으면 {@code false}로 본다. */
    public boolean inProgress() {
        return Boolean.TRUE.equals(building);
    }

    /**
     * 이 빌드에 포함된 커밋 중 가장 최근 것. 변경집합이 비어 있으면 {@code null}이다.
     *
     * <p>Why: 배열 순서가 시간순이라는 보장을 확인하지 못했으므로 {@code timestamp}로 고른다.
     * 같은 값이면 뒤에 온 것을 택한다 — 한 번에 여러 커밋을 푸시하면 항목이 여럿 온다(실측).
     */
    public ChangeItem latestChange() {
        ChangeItem latest = null;
        for (ChangeItem item : changeItems()) {
            if (latest == null || item.timestampOrZero() >= latest.timestampOrZero()) {
                latest = item;
            }
        }
        return latest;
    }

    /**
     * 두 키를 합쳐 변경집합 항목을 펼친다.
     *
     * <p><b>job 종류에 따라 키 이름이 다르다</b>(실측) — Pipeline은 {@code changeSets}(배열),
     * Freestyle은 {@code changeSet}(단수 객체)다. 하나만 보면 그 반대쪽 job에서 커밋 정보가
     * 통째로 비어 버린다.
     */
    private List<ChangeItem> changeItems() {
        List<ChangeItem> items = new ArrayList<>();
        for (ChangeSet set : changeSets == null ? List.<ChangeSet>of() : changeSets) {
            addItems(items, set);
        }
        addItems(items, changeSet);
        return items;
    }

    private static void addItems(List<ChangeItem> target, ChangeSet set) {
        if (set != null && set.items() != null) {
            target.addAll(set.items());
        }
    }

    /**
     * 화면에 쓸 커밋 정보. 이 빌드의 변경집합이 비어 있으면 <b>직전 빌드에서 가져온다</b>.
     *
     * <p><b>Why: 빈 변경집합은 "변경이 없었다"가 아니라 "직전 빌드와 같은 커밋"이다.</b> Jenkins의
     * {@code changeSets}는 직전 빌드 대비 변경집합이라, 같은 커밋을 두 번 빌드하면 번호가 큰 쪽이
     * 빈다. 실측에서 MR 빌드 10건 중 5건이 비었고, 검증 가능한 3쌍 전부 직전 빌드와
     * {@code SHA1}이 같았다. 채우지 않으면 목록의 사람 칸 절반이 공백이 된다.
     *
     * <p><b>{@code SHA1}이 다르면 따라가지 않는다</b> — 다른 커밋이므로 가져오면 거짓이 된다.
     * 번호가 하나 작은 빌드를 무조건 따라가서는 안 되는 이유다.
     *
     * @param previous 직전 빌드. 없거나 조회 범위를 벗어났으면 {@code null}
     * @return 커밋 정보. 직전 빌드로도 채울 수 없으면 {@code null}
     */
    public ChangeItem effectiveChange(JenkinsBuild previous) {
        ChangeItem own = latestChange();
        if (own != null) {
            return own;
        }
        if (previous == null) {
            return null;
        }
        String revision = builtRevision();
        if (revision == null || !revision.equals(previous.builtRevision())) {
            return null;
        }
        return previous.latestChange();
    }

    /**
     * 실제로 빌드된 리비전의 SHA1. 없으면 {@code null}이다.
     *
     * <p><b>이 값을 커밋 해시로 내보내지 않는다</b> — MR 빌드에서는 Jenkins가 만든 머지 커밋이라
     * 사용자가 GitLab에서 본 적 없는 해시다. 화면에 쓰는 해시는
     * {@link ChangeItem#commitId()}다. 여기서는 "직전 빌드와 같은 커밋인가"만 판정한다.
     */
    public String builtRevision() {
        Branch branch = firstBranch();
        return branch == null ? null : branch.sha1();
    }

    /**
     * 빌드된 브랜치 이름. {@code origin/} 접두사가 붙은 채로 온다(실측: {@code origin/develop}).
     * 없으면 {@code null}이다.
     */
    public String builtBranchName() {
        Branch branch = firstBranch();
        return branch == null ? null : branch.name();
    }

    /** 빌드를 일으킨 원인. 여러 Action에 흩어져 있고 같은 원인이 두 번 오는 것도 봤다(실측). */
    public List<Cause> causes() {
        return actions == null ? List.of() : actions.stream()
                .map(Action::causes)
                .filter(causes -> causes != null)
                .flatMap(List::stream)
                .toList();
    }

    private Branch firstBranch() {
        if (actions == null) {
            return null;
        }
        return actions.stream()
                .map(Action::lastBuiltRevision)
                .filter(revision -> revision != null && revision.branch() != null)
                .flatMap(revision -> revision.branch().stream())
                .findFirst()
                .orElse(null);
    }

    /**
     * 빌드에 붙은 Action 하나.
     *
     * <p>종류가 여러 가지 섞여 오는데({@code ParametersAction}, {@code EnvActionImpl} 등) 우리가
     * 쓰는 필드를 가진 것은 원인({@code CauseAction})과 SCM 정보({@code BuildData})뿐이다.
     * 나머지 항목은 두 필드가 모두 {@code null}로 온다.
     *
     * @param lastBuiltRevision 일반 job은 {@code hudson.plugins.git.util.BuildData}가 준다.
     *                          <b>멀티브랜치는 이 필드가 없다</b> — 그쪽은
     *                          {@code SCMRevisionAction}을 쓴다(실측)
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Action(List<Cause> causes, Revision lastBuiltRevision) {}

    /**
     * @param className        Jenkins 원인 클래스 FQCN. 플러그인이 늘리는 열린 집합이다
     * @param shortDescription 사람이 읽는 한 줄. GitLab MR 빌드는 <b>여기에만</b> MR 번호와
     *                         소스·타겟 브랜치가 들어 있다(구조화된 필드가 없다)
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Cause(@JsonProperty("_class") String className, String shortDescription) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Revision(List<Branch> branch) {}

    /** @param sha1 Jenkins가 대문자 {@code SHA1}로 준다 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Branch(@JsonProperty("SHA1") String sha1, String name) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ChangeSet(List<ChangeItem> items) {}

    /**
     * @param commitId  사용자가 푸시한 커밋 해시
     * @param msg       커밋 메시지
     * @param author    커밋 작성자. {@code fullName}이 실제 GitLab 사용자명이다(실측)
     * @param timestamp 커밋 시각(epoch ms). 여러 커밋 중 최근 것을 고를 때만 쓴다
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ChangeItem(String commitId, String msg, Long timestamp, Author author) {

        /** 작성자 이름. 없으면 {@code null}이다. */
        public String authorNameOrNull() {
            return author == null ? null : author.fullName();
        }

        /** 정렬용 시각. 값이 없으면 {@code 0}이라 배열 순서가 그대로 순서 결정을 이어받는다. */
        long timestampOrZero() {
            return timestamp == null ? 0L : timestamp;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Author(String fullName) {}
}
