package com.sixmen.backend.integration.jenkins.service;

import com.sixmen.backend.integration.jenkins.client.JenkinsClient;
import com.sixmen.backend.integration.jenkins.domain.JenkinsConnection;
import com.sixmen.backend.integration.jenkins.dto.JenkinsBuildRequest;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobParametersResponse;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobParametersResponse.Parameter;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobParametersResponse.ParameterType;
import com.sixmen.backend.integration.jenkins.exception.JenkinsApiException;
import com.sixmen.backend.integration.jenkins.repository.JenkinsConnectionRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.workspace.service.WorkspaceToolContextService;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 대시보드에서 Jenkins job을 직접 빌드한다.
 *
 * <p>웹훅 주입은 {@link JenkinsJobInjectionService}가, 연동 자체는
 * {@link JenkinsConnectionService}가 다룬다. 여기는 우리 DB를 쓰지 않고 Jenkins만 호출한다 —
 * 빌드 결과는 기존 웹훅 수신 경로로 들어와 SSE로 나간다.
 *
 * <p><b>빌드 전에 파라미터 정의를 반드시 조회한다.</b> 파라미터 유무에 따라 Jenkins 엔드포인트가
 * 갈리는데 양방향 모두 400으로 거절되기 때문이다 — 정의를 모르면 어느 쪽을 쓸지 정할 수 없다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class JenkinsBuildTriggerService {

    private final JenkinsConnectionRepository connectionRepository;
    private final JenkinsClient jenkinsClient;
    private final OAuthTokenCipher cipher;
    private final WorkspaceToolContextService toolContextService;

    /**
     * job의 파라미터 정의를 조회한다. 프론트가 입력 폼을 그릴 때 쓴다.
     *
     * <p>조회는 워크스페이스 멤버 전원에게 허용한다 — 빌드 자체가 멤버 전원에게 열려 있다.
     */
    public JenkinsJobParametersResponse parameters(Long userId, Long workspaceId, String jobName) {
        toolContextService.requireMember(userId, workspaceId);
        return fetchParameters(requireConnection(workspaceId), jobName);
    }

    /**
     * 빌드를 트리거한다. 큐에 넣는 것까지가 이 메서드의 책임이다.
     *
     * <p>빌드 번호는 큐에서 실행으로 넘어가야 정해지므로 즉시 알 수 없다. 완료는 웹훅으로 들어와
     * {@code cicd.build} SSE로 나간다.
     *
     * <p>Why: 트리거를 OWNER가 아니라 <b>멤버 전원</b>에게 연다. 재빌드는 팀원이 일상적으로 하는
     * 동작이고, OWNER만 열면 Jenkins를 직접 쓰는 것보다 대시보드가 불편해진다. 주입·제거를 OWNER로
     * 묶은 것은 그쪽이 사용자의 job <b>설정</b>을 바꾸기 때문이다.
     *
     * @param userId 호출자 ID. 워크스페이스 멤버여야 한다
     */
    public void build(Long userId, Long workspaceId, JenkinsBuildRequest request) {
        toolContextService.requireMember(userId, workspaceId);
        JenkinsConnection connection = requireConnection(workspaceId);

        String jobName = request.jobName();
        JenkinsJobParametersResponse definitions = fetchParameters(connection, jobName);
        if (definitions.hasPassword()) {
            throw JenkinsApiException.passwordParameterUnsupported(jobName);
        }

        Map<String, String> parameters = request.parametersOrEmpty();
        validateChoices(definitions, parameters);

        if (definitions.parameters().isEmpty()) {
            jenkinsClient.triggerBuild(connection.getJenkinsUrl(), connection.getJenkinsUsername(),
                    apiKey(connection), jobName);
        } else {
            jenkinsClient.triggerBuildWithParameters(connection.getJenkinsUrl(),
                    connection.getJenkinsUsername(), apiKey(connection), jobName, parameters);
        }

        // Why: 요청자를 남긴다. 트리거를 멤버 전원에게 열었으므로 "누가 이 빌드를 돌렸나"에
        // 답할 수 있어야 한다. 파라미터 값은 남기지 않는다 — 비밀 파라미터는 막았지만 값 자체가
        // 사용자 데이터다.
        log.info("Jenkins 수동 빌드 요청: workspace={}, user={}, job={}, 파라미터={}건",
                workspaceId, userId, jobName, parameters.size());
    }

    // ── 내부 유틸리티 ──────────────────────────────────────────────────────────

    /**
     * 선택형 파라미터가 선택지 안의 값인지 확인한다.
     *
     * <p>Why: 그대로 Jenkins에 넘기면 500이 돌아온다(실측). 그러면 우리 응답은 502 "Jenkins 서버
     * 오류"가 되어 사용자가 자기 입력이 틀렸다는 것을 알 수 없다. 선택지는 조회 응답에 이미
     * 있으므로 추가 왕복도 없다.
     */
    private void validateChoices(
            JenkinsJobParametersResponse definitions, Map<String, String> parameters) {
        for (Parameter parameter : definitions.parameters()) {
            if (parameter.type() != ParameterType.CHOICE) {
                continue;
            }
            String given = parameters.get(parameter.name());
            if (given != null && !parameter.choices().contains(given)) {
                throw JenkinsApiException.invalidChoice(parameter.name(), parameter.choices());
            }
        }
    }

    private JenkinsJobParametersResponse fetchParameters(
            JenkinsConnection connection, String jobName) {
        return JenkinsJobParametersResponse.from(jobName, jenkinsClient.fetchJobParameters(
                connection.getJenkinsUrl(), connection.getJenkinsUsername(),
                apiKey(connection), jobName));
    }

    private JenkinsConnection requireConnection(Long workspaceId) {
        return connectionRepository.findByWorkspaceId(workspaceId)
                .orElseThrow(JenkinsApiException::notConnected);
    }

    private String apiKey(JenkinsConnection connection) {
        return cipher.decrypt(connection.getEncryptedApiKey());
    }
}
