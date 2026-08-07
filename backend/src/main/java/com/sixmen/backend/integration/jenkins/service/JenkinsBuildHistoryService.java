package com.sixmen.backend.integration.jenkins.service;

import com.sixmen.backend.ai.buildlog.dto.BuildLogAnalysisResponse;
import com.sixmen.backend.ai.buildlog.service.BuildLogAnalysisJobService;
import com.sixmen.backend.integration.jenkins.client.JenkinsBuild;
import com.sixmen.backend.integration.jenkins.client.JenkinsClient;
import com.sixmen.backend.integration.jenkins.domain.JenkinsBuildStatus;
import com.sixmen.backend.integration.jenkins.domain.JenkinsConnection;
import com.sixmen.backend.integration.jenkins.dto.JenkinsBuildDetailResponse;
import com.sixmen.backend.integration.jenkins.dto.JenkinsBuildHistoryResponse;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobStatusResponse;
import com.sixmen.backend.integration.jenkins.exception.JenkinsApiException;
import com.sixmen.backend.integration.jenkins.repository.JenkinsBuildStatusRepository;
import com.sixmen.backend.integration.jenkins.repository.JenkinsConnectionRepository;
import com.sixmen.backend.integration.jenkins.repository.JenkinsJobInjectionRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.workspace.service.WorkspaceToolContextService;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 주입된 job의 빌드 이력과 상세를 조회한다.
 *
 * <p>화면은 3단이다 — 주입된 job 목록(1단) → job의 최근 빌드(2단) → 빌드 한 건의 상세(3단).
 * 1단만 우리 DB에서 나오고 2·3단은 Jenkins REST가 유일한 출처다. 웹훅 수신 경로
 * ({@link JenkinsWebhookService})는 job당 최근 1건만 저장하므로 이력이 되지 않는다(ADR-0014 결정 2).
 *
 * <p><b>2단 조회가 저장 행을 갱신한다</b>(ADR-0017). 웹훅이 유실되면 1단의 색이 낡은 채로 남는데,
 * 같은 화면에서 2단을 펼치면 최신 결과가 함께 보여 모순이 사용자 눈에 드러나기 때문이다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class JenkinsBuildHistoryService {

    /**
     * 커밋 정보를 찾아 직전 빌드를 거슬러 올라갈 상한. 이력이 5건 고정이므로 그 범위를 넘겨
     * 따라가지 않는다 — 목록에서 보이지 않는 빌드까지 왕복을 늘릴 이유가 없다.
     */
    private static final int MAX_PREVIOUS_BUILD_HOPS = 5;

    private final JenkinsConnectionRepository connectionRepository;
    private final JenkinsJobInjectionRepository injectionRepository;
    private final JenkinsBuildStatusRepository buildStatusRepository;
    private final JenkinsClient jenkinsClient;
    private final OAuthTokenCipher cipher;
    private final WorkspaceToolContextService toolContextService;
    private final BuildLogAnalysisJobService analysisJobService;

    /**
     * 주입된 job과 각 job의 최근 빌드 결과를 조회한다(1단).
     *
     * <p>Why: Jenkins를 호출하지 않고 DB 두 테이블만 읽는다. 헤더 드롭다운은 페이지마다 열리는데
     * {@code GET /jenkins/jobs}는 호출마다 Script Console에 Groovy를 POST하므로 무겁고, Jenkins가
     * 죽으면 502가 되어 드롭다운이 열리지도 않는다.
     *
     * <p>Why: <b>연동 존재를 요구하지 않는다.</b> 연동을 해제하면 주입 기록도 함께 지워지므로
     * 연동이 없는 워크스페이스는 자연히 빈 목록이 된다. 매 페이지에서 404를 내는 것보다 낫고,
     * 연동 여부는 {@code GET /jenkins/connection}이 답한다.
     *
     * <p><b>Jenkins에서 직접 삭제된 job은 여기에 남는다.</b> 조회 중에 DB를 지우지 않기 때문이다 —
     * 일시적인 404(권한 변동, 이름 변경 중)로 정상 기록을 되돌릴 수 없이 날리게 된다. 사용자가
     * 그 job을 호버하면 2단이 404를 주고, 정리는 정상 경로인 주입 해제({@code all=true})가 한다.
     */
    public JenkinsJobStatusResponse jobStatuses(Long userId, Long workspaceId) {
        toolContextService.requireMember(userId, workspaceId);
        return JenkinsJobStatusResponse.from(
                injectionRepository.findByWorkspaceId(workspaceId),
                buildStatusRepository.findByWorkspaceId(workspaceId));
    }

    /**
     * job의 최근 빌드 목록을 조회하고, 저장된 최근 빌드 상태를 함께 맞춘다(2단).
     *
     * <p>조회는 워크스페이스 멤버 전원에게 허용한다 — 빌드 트리거가 이미 멤버 전원에게 열려 있다
     * (ADR-0016 결정 4).
     *
     * @throws JenkinsApiException 연동이 없거나(404) job이 없거나(404) 호출에 실패한 경우
     */
    @Transactional
    public JenkinsBuildHistoryResponse recentBuilds(Long userId, Long workspaceId, String jobName) {
        toolContextService.requireMember(userId, workspaceId);
        JenkinsConnection connection = requireConnection(workspaceId);

        List<JenkinsBuild> builds = jenkinsClient.fetchRecentBuilds(connection.getJenkinsUrl(),
                connection.getJenkinsUsername(), apiKey(connection), jobName);
        healLatestBuildStatus(workspaceId, jobName, builds);
        return JenkinsBuildHistoryResponse.from(jobName, builds);
    }

    /**
     * 빌드 한 건의 상세를 조회한다(3단).
     *
     * <p>AI 로그 분석의 상태를 함께 담는다. <b>Jenkins를 한 번 더 호출하지는 않는다</b> — 우리 DB의
     * 작업 행 한 건을 읽는 것이고, 새로고침 후에도 화면이 "분석 중"을 복원할 수 있어야 한다(ADR-0018).
     *
     * @throws JenkinsApiException 연동이 없거나(404) job·빌드가 없거나(404) 호출에 실패한 경우
     */
    public JenkinsBuildDetailResponse buildDetail(
            Long userId, Long workspaceId, String jobName, int buildNumber) {
        toolContextService.requireMember(userId, workspaceId);
        JenkinsConnection connection = requireConnection(workspaceId);

        JenkinsBuild build = jenkinsClient.fetchBuild(connection.getJenkinsUrl(),
                connection.getJenkinsUsername(), apiKey(connection), jobName, buildNumber);
        return JenkinsBuildDetailResponse.from(jobName, connection.getJenkinsUrl(), build,
                previousBuildIfChangeSetEmpty(connection, jobName, build),
                analysisJobService.findLatest(workspaceId, jobName, buildNumber)
                        .map(BuildLogAnalysisResponse::from)
                        .orElse(null));
    }

    /**
     * 변경집합이 빈 빌드일 때만 직전 빌드를 거슬러 올라가 커밋 정보가 있는 빌드를 찾는다.
     *
     * <p>Why: 빈 변경집합은 "변경이 없었다"가 아니라 "직전 빌드와 같은 커밋"이다. 빌드 절반이
     * 그렇기 때문에(실측) 보완하지 않으면 상세 카드의 커밋 칸 절반이 비어 보인다. 비지 않은
     * 빌드에서는 왕복이 아예 일어나지 않는다.
     *
     * <p><b>한 칸만 보면 부족하다</b> — 같은 커밋을 세 번 이상 재빌드하면 직전 빌드도 비어 있어
     * 거기서 멈춘다. {@code SHA1}이 이어지는 동안 계속 따라간다.
     *
     * @return 커밋 정보가 있는 조상 빌드. 없으면 {@code null}
     */
    private JenkinsBuild previousBuildIfChangeSetEmpty(
            JenkinsConnection connection, String jobName, JenkinsBuild build) {
        JenkinsBuild current = build;
        for (int hop = 0; hop < MAX_PREVIOUS_BUILD_HOPS; hop++) {
            if (current.latestChange() != null) {
                return current == build ? null : current;
            }
            JenkinsBuild previous = jenkinsClient.fetchPreviousBuild(connection.getJenkinsUrl(),
                    connection.getJenkinsUsername(), apiKey(connection), jobName, current.number());
            String revision = current.builtRevision();
            if (previous == null || revision == null
                    || !revision.equals(previous.builtRevision())) {
                return null;
            }
            current = previous;
        }
        // Why: 여기까지 오면 같은 커밋을 상한만큼 재빌드한 것이다. 더 따라가지 않고 비운다 —
        // 커밋 한 줄을 채우려고 왕복을 무한히 늘릴 이유가 없다.
        log.debug("직전 빌드를 {}회 따라갔으나 변경집합을 찾지 못했습니다: job={}, build=#{}",
                MAX_PREVIOUS_BUILD_HOPS, jobName, build.number());
        return null;
    }

    // ── 내부 유틸리티 ──────────────────────────────────────────────────────────

    /**
     * 이력에서 읽은 최신 결과로 저장 행을 맞춘다(자기 치유, ADR-0017).
     *
     * <p><b>진행 중인 빌드는 건너뛴다</b> — 결과가 아직 없어 저장할 값이 없다. 목록에서 결과가
     * 확정된 가장 최신 빌드를 쓴다.
     *
     * <p>역행 가드는 웹훅 경로와 같다(ADR-0014 결정 4). 이력에서 읽은 번호가 저장값보다 작을 일은
     * 없지만, 저장 행의 불변식을 두 경로가 다르게 다루면 안 된다.
     */
    private void healLatestBuildStatus(Long workspaceId, String jobName, List<JenkinsBuild> builds) {
        JenkinsBuild latest = builds.stream()
                .filter(build -> build.result() != null)
                .findFirst()
                .orElse(null);
        if (latest == null) {
            return;
        }
        if (jobName.length() > JenkinsBuildStatus.JOB_FULL_NAME_MAX_LENGTH) {
            // Why: 컬럼 길이를 넘으면 insert가 실패해 조회 전체가 500이 된다. 저장만 포기한다 —
            // 이력 자체는 돌려줄 수 있다. 수신 경로도 같은 값으로 같은 판단을 한다.
            log.warn("Jenkins job full name이 저장 한계를 넘어 빌드 상태를 갱신하지 않습니다: "
                    + "workspaceId={}, 길이={}", workspaceId, jobName.length());
            return;
        }

        Optional<JenkinsBuildStatus> existing =
                buildStatusRepository.findByWorkspaceIdAndJobFullName(workspaceId, jobName);
        if (existing.isEmpty()) {
            buildStatusRepository.save(new JenkinsBuildStatus(
                    workspaceId, jobName, latest.number(), latest.result()));
            return;
        }
        JenkinsBuildStatus stored = existing.get();
        if (latest.number() <= stored.getBuildNumber()) {
            return;
        }
        log.info("Jenkins 빌드 상태를 이력 조회 결과로 갱신합니다: workspaceId={}, job={}, "
                        + "저장된 build=#{} → #{}",
                workspaceId, jobName, stored.getBuildNumber(), latest.number());
        stored.updateBuild(latest.number(), latest.result());
    }

    private JenkinsConnection requireConnection(Long workspaceId) {
        return connectionRepository.findByWorkspaceId(workspaceId)
                .orElseThrow(JenkinsApiException::notConnected);
    }

    private String apiKey(JenkinsConnection connection) {
        return cipher.decrypt(connection.getEncryptedApiKey());
    }
}
