package com.sixmen.backend.integration.jenkins.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.integration.jenkins.domain.JenkinsBuildStatus;
import com.sixmen.backend.integration.jenkins.domain.JenkinsConnection;
import com.sixmen.backend.integration.jenkins.dto.JenkinsBuildPayload;
import com.sixmen.backend.integration.jenkins.repository.JenkinsBuildStatusRepository;
import com.sixmen.backend.integration.jenkins.repository.JenkinsConnectionRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.integration.oauth.OAuthTokenException;
import com.sixmen.backend.notification.event.CicdBuildEvent;
import com.sixmen.backend.notification.eventbus.DashboardEventBus;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Jenkins Notification 플러그인에서 보내는 빌드 이벤트 수신 처리.
 *
 * <p>수신 → 검증 → 파싱 → job별 최근 빌드 상태 저장 → SSE 발행까지 한다. 상세·이력 조회는
 * 이 경로에 없다 — 사용자가 클릭하면 그때 Jenkins API로 조회한다(별도 티켓).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class JenkinsWebhookService {

    private final JenkinsConnectionRepository repository;
    private final OAuthTokenCipher cipher;
    private final ObjectMapper objectMapper;
    private final JenkinsBuildStatusRepository buildStatusRepository;
    private final DashboardEventBus eventBus;

    /**
     * 빌드 이벤트를 수신해 발신자를 검증하고, 최근 빌드 상태를 갱신한 뒤 SSE로 알린다.
     *
     * <p>토큰 검증만 401로 거부한다. 그 뒤 단계(파싱 실패·처리할 수 없는 phase·역행한 빌드 번호)는
     * 조용히 넘기고 200으로 응답한다 — 우리가 주입하는 엔드포인트는 {@code retries=3}이라 4xx를
     * 주면 같은 페이로드가 세 번 더 온다. 재시도해도 결과가 같은 실패는 알릴 이유가 없다.
     *
     * @param workspaceId   경로 변수로 받은 워크스페이스 ID
     * @param receivedToken 경로 마지막 세그먼트의 토큰. Jenkins Credential에 저장된 URL에서 온다
     * @param payload       Jenkins 빌드 이벤트 JSON 페이로드
     * @throws ResponseStatusException 401 — 연동이 없거나 토큰 불일치
     */
    @Transactional
    public void receive(Long workspaceId, String receivedToken, String payload) {
        JenkinsConnection connection = repository.findByWorkspaceId(workspaceId).orElse(null);
        if (connection == null) {
            // Why: 연동이 없으면 404가 아닌 401로 응답한다.
            // 워크스페이스 존재 여부가 공개 경로를 통해 누출되는 것을 막기 위함이다.
            log.warn("Jenkins webhook received for unknown workspace {}", workspaceId);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid webhook token.");
        }

        String rejectionReason = rejectionReason(receivedToken, connection.getWebhookSecret());
        if (rejectionReason != null) {
            // Why: 응답은 원인을 구분하지 않고 항상 동일한 401을 돌려준다(발신자에게 힌트를 주지 않는다).
            // 원인은 로그에만 남긴다 — 연동 설정 중 거부 이유를 알 수 없으면 디버깅이 불가능하다.
            log.warn("Jenkins webhook rejected for workspace {}: {}", workspaceId, rejectionReason);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid webhook token.");
        }

        JenkinsBuildPayload parsed = parse(workspaceId, payload);
        if (parsed == null) {
            return;
        }
        if (!parsed.isFinalized()) {
            // Why: 우리가 주입하는 엔드포인트는 event=finalized 고정이라 평소엔 오지 않는다.
            // 사용자가 job 설정을 직접 바꾼 경우에만 도착한다 — 버린다(ADR-0010 결정 4).
            return;
        }
        if (!parsed.isComplete()) {
            log.warn("Jenkins 빌드 이벤트에 필요한 값이 없습니다: workspaceId={}", workspaceId);
            return;
        }

        String jobFullName = parsed.jobFullName();
        if (jobFullName.length() > JenkinsBuildStatus.JOB_FULL_NAME_MAX_LENGTH) {
            // Why: 컬럼 길이를 넘으면 insert가 실패해 500이 되고, 엔드포인트가 retries=3이라
            // 같은 요청이 네 번 온다. 그 500 응답 경로에는 검증 토큰이 실려 있다.
            // 저장할 수 없는 job이므로 여기서 버린다. 이름 자체는 길어서 로그에 남기지 않는다.
            log.warn("Jenkins job full name이 저장 한계를 넘어 무시합니다: workspaceId={}, 길이={}",
                    workspaceId, jobFullName.length());
            return;
        }
        int buildNumber = parsed.build().number();
        String status = parsed.build().status();

        if (!updateLatestBuild(workspaceId, jobFullName, buildNumber, status)) {
            return;
        }

        log.info("Jenkins 빌드 이벤트를 수신했습니다: workspaceId={}, job={}, build=#{}, status={}",
                workspaceId, jobFullName, buildNumber, status);
        publish(workspaceId, jobFullName, buildNumber, status, logUrl(connection, parsed.build().url()));
    }

    /**
     * job의 최근 빌드 상태를 갱신한다.
     *
     * <p>저장된 번호보다 <b>크지 않으면</b> 아무것도 하지 않는다. 근접해 끝난 빌드가 역순으로
     * 도착해 최신 상태를 과거로 덮는 것을 막고, 동시에 {@code retries=3} 재전송도 흡수한다
     * (ADR-0014 결정 4).
     *
     * @return 갱신했으면 {@code true}, 무시했으면 {@code false}
     */
    private boolean updateLatestBuild(Long workspaceId, String jobFullName, int buildNumber, String status) {
        Optional<JenkinsBuildStatus> existing =
                buildStatusRepository.findByWorkspaceIdAndJobFullName(workspaceId, jobFullName);
        if (existing.isEmpty()) {
            buildStatusRepository.save(new JenkinsBuildStatus(workspaceId, jobFullName, buildNumber, status));
            return true;
        }

        JenkinsBuildStatus latest = existing.get();
        if (buildNumber <= latest.getBuildNumber()) {
            log.debug("이미 처리한 빌드이거나 역순 도착이라 무시합니다: workspaceId={}, job={}, build=#{}, 저장된 build=#{}",
                    workspaceId, jobFullName, buildNumber, latest.getBuildNumber());
            return false;
        }
        latest.updateBuild(buildNumber, status);
        return true;
    }

    private void publish(Long workspaceId, String jobFullName, int buildNumber, String status, String logUrl) {
        try {
            eventBus.publish(new CicdBuildEvent(
                    workspaceId, jobFullName, buildNumber, status, logUrl, Instant.now()));
        } catch (RuntimeException e) {
            // Why: 발행 실패가 웹훅 응답을 막으면 Jenkins가 재전송하고, 그 재전송은 역행 가드에
            // 걸려 어차피 무시된다. 저장은 이미 끝났으므로 알림만 포기한다.
            log.warn("SSE 이벤트 발행에 실패했습니다: workspaceId={}, job={}", workspaceId, jobFullName, e);
        }
    }

    /**
     * Jenkins 콘솔 로그 페이지 URL을 조립한다(ADR-0010 결정 10).
     *
     * <p>페이로드의 {@code build.full_url}은 쓰지 않는다 — Jenkins가 자기 설정값을 넣어
     * {@code http://localhost:8088/...}로 오는 것이 실측으로 확인됐다. 우리가 저장한
     * {@code jenkins_url}(트레일링 슬래시 없음)과 상대 경로를 이어붙인다.
     */
    private String logUrl(JenkinsConnection connection, String buildPath) {
        // Why: 실측 build.url은 늘 슬래시로 끝나지만(job/.../42/), 없이 와도 ...42console으로
        // 붙지 않도록 정규화한다. 붙어 있으면 그대로 둔다.
        String normalizedPath = buildPath.endsWith("/") ? buildPath : buildPath + "/";
        return connection.getJenkinsUrl() + "/" + normalizedPath + "console";
    }

    /** @return 파싱 결과. 실패하면 {@code null} */
    private JenkinsBuildPayload parse(Long workspaceId, String payload) {
        if (payload == null || payload.isBlank()) {
            log.warn("Jenkins 빌드 이벤트 본문이 비어 있습니다: workspaceId={}", workspaceId);
            return null;
        }
        try {
            return objectMapper.readValue(payload, JenkinsBuildPayload.class);
        } catch (Exception e) {
            // Why: 본문은 로그에 남기지 않는다. loglines 설정에 따라 빌드 로그가 실려 올 수 있고
            // 거기에는 실행자 실명이 들어간다(decisions-later.md "Jenkins 빌드 로그 정제 범위").
            log.warn("Jenkins 빌드 이벤트를 파싱하지 못했습니다: workspaceId={}", workspaceId, e);
            return null;
        }
    }

    /**
     * 경로에서 받은 토큰을 DB에 암호화 저장된 secret과 비교한다.
     *
     * <p>secret은 {@link OAuthTokenCipher}로 암호화돼 있어 복호화한 뒤 비교한다. AES-GCM은
     * 암호화마다 IV가 달라 같은 평문도 암호문이 매번 다르므로, 암호문끼리는 비교할 수 없다.
     * 복호화한 평문끼리 비교는 타이밍 공격 방지를 위해 {@link MessageDigest#isEqual}을 사용한다.
     *
     * @return 거부 사유. 유효하면 {@code null}
     */
    private String rejectionReason(String receivedToken, String encryptedExpectedSecret) {
        if (receivedToken == null || receivedToken.isBlank()) {
            return "경로에 토큰이 없음";
        }
        String expectedSecret;
        try {
            expectedSecret = cipher.decrypt(encryptedExpectedSecret);
        } catch (OAuthTokenException exception) {
            // Why: 저장된 secret을 복호화할 수 없으면(키 교체 등) 비교 자체가 불가능하다.
            // 다른 거부 사유와 마찬가지로 401로만 응답하고, 원인은 로그에만 남긴다.
            log.warn("Jenkins webhook secret 복호화 실패", exception);
            return "저장된 secret을 복호화할 수 없음";
        }
        byte[] receivedBytes = receivedToken.getBytes(StandardCharsets.UTF_8);
        byte[] expectedBytes = expectedSecret.getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(receivedBytes, expectedBytes)) {
            return "경로 토큰이 등록된 secret과 다름";
        }
        return null;
    }
}
