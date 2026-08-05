package com.sixmen.backend.integration.jenkins.service;

import com.sixmen.backend.integration.jenkins.client.JenkinsClient;
import com.sixmen.backend.integration.jenkins.client.JenkinsJobScriptResult;
import com.sixmen.backend.integration.jenkins.client.JenkinsJobScriptResult.JobState;
import com.sixmen.backend.integration.jenkins.domain.JenkinsConnection;
import com.sixmen.backend.integration.jenkins.domain.JenkinsJobInjection;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobActionResponse;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobActionResponse.Outcome;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobActionResponse.Result;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobInjectRequest;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobListResponse;
import com.sixmen.backend.integration.jenkins.exception.JenkinsApiException;
import com.sixmen.backend.integration.jenkins.repository.JenkinsConnectionRepository;
import com.sixmen.backend.integration.jenkins.repository.JenkinsJobInjectionRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.workspace.service.WorkspaceToolContextService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Jenkins job 목록 조회와 웹훅 엔드포인트 주입·제거.
 *
 * <p>연동 자체(플러그인·Credential)는 {@link JenkinsConnectionService}가 다룬다. job은 연동 이후에도
 * 추가·삭제되므로 주입은 반복 호출되는 별개 작업이다(ADR-0010 결정 6).
 *
 * <p>주입 여부는 DB 기록만으로 판단하지 않고 {@code LIST}로 Jenkins의 실제 상태를 함께 본다
 * (ADR-0011 결정 1). 부분 실패를 job별로 보고하는 이유는 ADR-0011 결정 5 참조.
 *
 * <p>{@code @Transactional} 안에서 외부 HTTP를 호출하는 트레이드오프는
 * {@link JenkinsConnectionService}와 같게 가져간다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class JenkinsJobInjectionService {

    private final JenkinsConnectionRepository connectionRepository;
    private final JenkinsJobInjectionRepository injectionRepository;
    private final JenkinsClient jenkinsClient;
    private final OAuthTokenCipher cipher;
    private final WorkspaceToolContextService toolContextService;
    private final JenkinsWebhookUrlFactory webhookUrlFactory;

    /**
     * job 목록과 주입 현황을 조회한다. Jenkins 상태를 바꾸지 않는다.
     *
     * <p>조회는 워크스페이스 멤버 전원에게 허용한다 — 팀원이 어느 job에 알림이 걸렸는지 확인해야 한다.
     */
    public JenkinsJobListResponse listJobs(Long userId, Long workspaceId) {
        toolContextService.requireMember(userId, workspaceId);
        JenkinsConnection connection = requireConnection(workspaceId);

        Set<String> recorded = injectionRepository.findByWorkspaceId(workspaceId).stream()
                .map(JenkinsJobInjection::getJobFullName)
                .collect(Collectors.toSet());

        return JenkinsJobListResponse.from(list(connection), recorded);
    }

    /**
     * 웹훅 엔드포인트를 주입한다. {@code all=true}면 주입 가능한 job 전체가 대상이다.
     *
     * <p>이미 주입된 job은 Jenkins를 건드리지 않고 건너뛴다. job 하나가 실패해도 나머지는
     * 처리하며, 무엇이 어떻게 됐는지는 job별 {@link Outcome}으로 돌려준다.
     *
     * @param userId 호출자 ID. OWNER여야 한다
     */
    @Transactional
    public JenkinsJobActionResponse inject(
            Long userId, Long workspaceId, JenkinsJobInjectRequest request) {
        // Why: 주입은 사용자의 Jenkins job 설정을 바꾸는 특권 작업이다. 연동 등록과 같게 OWNER로 제한한다.
        toolContextService.requireOwner(userId, workspaceId);
        JenkinsConnection connection = requireConnection(workspaceId);

        // Credential 동기화는 여기서 한다 — 주입 대상이 0건이어도 실행돼야 한다(ADR-0013).
        Map<String, JobState> actual = indexByName(syncCredentialAndList(connection));
        Map<String, JenkinsJobInjection> records = indexRecords(workspaceId);
        List<String> requested = request.targetsAll()
                ? List.copyOf(actual.keySet())
                : request.distinctJobNames();

        Map<String, Result> outcomes = new LinkedHashMap<>();
        List<String> targets = new ArrayList<>();

        for (String name : requested) {
            JobState state = actual.get(name);
            if (state == null) {
                outcomes.put(name, Result.notFound(name));
            } else if (state.injected() && records.containsKey(name)) {
                outcomes.put(name, Result.of(name, state.itemType(), Outcome.ALREADY_INJECTED));
            } else if (state.injected()) {
                // Why: Jenkins에는 이미 있고 우리 기록만 없다. Jenkins를 호출할 이유가 없다.
                injectionRepository.save(newRecord(workspaceId, state));
                outcomes.put(name, Result.of(name, state.itemType(), Outcome.RECORD_RESTORED));
            } else {
                // Why: 미주입 — 신규이거나, 기록은 있는데 Jenkins에서 사라진 drift다. 둘 다 주입한다.
                targets.add(name);
            }
        }

        if (!targets.isEmpty()) {
            Map<String, JobState> after = indexByName(inject(connection, targets));
            for (String name : targets) {
                JobState state = after.get(name);
                String itemType = state != null ? state.itemType() : actual.get(name).itemType();

                if (state == null) {
                    // Why: 조회와 주입 사이에 job이 삭제됐다.
                    outcomes.put(name, Result.notFound(name));
                } else if (state.failed()) {
                    outcomes.put(name, Result.failed(name, itemType, state.error()));
                } else if (!state.injected()) {
                    // Why: 예외 없이 끝났는데 엔드포인트가 없으면 저장이 반영되지 않은 것이다.
                    // 성공으로 기록하면 알림이 오지 않는 job을 "주입됨"으로 표시하게 된다.
                    outcomes.put(name, Result.failed(name, itemType,
                            "주입 후 엔드포인트가 확인되지 않았습니다."));
                } else if (records.containsKey(name)) {
                    records.get(name).reinjected(itemType);
                    outcomes.put(name, Result.of(name, itemType, Outcome.REINJECTED));
                } else {
                    injectionRepository.save(newRecord(workspaceId, state));
                    outcomes.put(name, Result.of(name, itemType, Outcome.INJECTED));
                }
            }
        }

        log.info("Jenkins 웹훅 주입: workspace={}, 요청={}건, Jenkins 호출={}건",
                workspaceId, requested.size(), targets.size());
        return new JenkinsJobActionResponse(List.copyOf(outcomes.values()));
    }

    /**
     * 주입한 웹훅 엔드포인트를 제거한다. 팀이 직접 설정한 다른 엔드포인트는 남긴다.
     *
     * <p>{@code all=true}는 "우리가 심은 것 전부"다 — DB 기록과 Jenkins에 실제로 붙어 있는 것의
     * 합집합을 대상으로 한다. 기록이 유실된 채 Jenkins에만 남은 엔드포인트도 함께 걷어내야
     * 해제가 완결된다.
     *
     * @param userId 호출자 ID. OWNER여야 한다
     */
    @Transactional
    public JenkinsJobActionResponse remove(
            Long userId, Long workspaceId, JenkinsJobInjectRequest request) {
        toolContextService.requireOwner(userId, workspaceId);
        JenkinsConnection connection = requireConnection(workspaceId);

        Map<String, JobState> actual = indexByName(list(connection));
        Map<String, JenkinsJobInjection> records = indexRecords(workspaceId);
        List<String> requested = request.targetsAll()
                ? allInjectedOrRecorded(actual, records)
                : request.distinctJobNames();

        Map<String, Result> outcomes = new LinkedHashMap<>();
        List<String> targets = new ArrayList<>();
        List<String> staleRecords = new ArrayList<>();

        for (String name : requested) {
            JobState state = actual.get(name);
            if (state == null) {
                // Why: Jenkins에서 job이 사라졌다. 남아 있는 우리 기록만 정리한다.
                if (records.containsKey(name)) {
                    staleRecords.add(name);
                }
                outcomes.put(name, Result.notFound(name));
            } else if (!state.injected()) {
                if (records.containsKey(name)) {
                    staleRecords.add(name);
                }
                outcomes.put(name, Result.of(name, state.itemType(), Outcome.NOT_INJECTED));
            } else {
                targets.add(name);
            }
        }

        if (!targets.isEmpty()) {
            Map<String, JobState> after = indexByName(remove(connection, targets));
            for (String name : targets) {
                JobState state = after.get(name);
                String itemType = state != null ? state.itemType() : actual.get(name).itemType();

                if (state == null) {
                    staleRecords.add(name);
                    outcomes.put(name, Result.notFound(name));
                } else if (state.failed()) {
                    outcomes.put(name, Result.failed(name, itemType, state.error()));
                } else if (state.injected()) {
                    // Why: 제거했다고 기록해버리면 Jenkins는 계속 알림을 보내는데 우리 화면에는
                    // 해제됐다고 표시된다. 기록을 남겨 재시도할 수 있게 한다.
                    outcomes.put(name, Result.failed(name, itemType,
                            "제거 후에도 엔드포인트가 남아 있습니다."));
                } else {
                    staleRecords.add(name);
                    outcomes.put(name, Result.of(name, itemType, Outcome.REMOVED));
                }
            }
        }

        if (!staleRecords.isEmpty()) {
            injectionRepository.deleteByWorkspaceIdAndJobFullNameIn(workspaceId, staleRecords);
        }

        log.info("Jenkins 웹훅 제거: workspace={}, 요청={}건, Jenkins 호출={}건",
                workspaceId, requested.size(), targets.size());
        return new JenkinsJobActionResponse(List.copyOf(outcomes.values()));
    }

    // ── 내부 유틸리티 ──────────────────────────────────────────────────────────

    private JenkinsConnection requireConnection(Long workspaceId) {
        return connectionRepository.findByWorkspaceId(workspaceId)
                .orElseThrow(JenkinsApiException::notConnected);
    }

    private JenkinsJobScriptResult list(JenkinsConnection connection) {
        return jenkinsClient.listJobs(connection.getJenkinsUrl(), connection.getJenkinsUsername(),
                apiKey(connection), connection.getJenkinsCredentialId());
    }

    /**
     * Credential을 현재 수신 URL로 맞추면서 job 목록을 조회한다(ADR-0013).
     *
     * <p>Why: Credential은 연동 때 한 번 써넣고 아무도 갱신하지 않았다. 서버 주소가 바뀌면 모든
     * job이 옛 주소로 알림을 보내며 조용히 실패했고, 복구는 워크스페이스마다 수동 재연동뿐이었다.
     * 주입 흐름은 어차피 조회로 시작하므로 여기에 얹으면 왕복이 늘지 않는다.
     *
     * <p>주입이 아니라 <b>조회</b>에 붙이는 이유: 주소가 바뀌어도 job 설정은 Credential 이름만
     * 참조하므로 그대로다. 그래서 "전부 이미 주입됨"이 되어 주입 대상이 0건이 되는데, 동기화를
     * 주입에 두면 정작 고쳐야 할 그 상황에서 실행되지 않는다.
     */
    private JenkinsJobScriptResult syncCredentialAndList(JenkinsConnection connection) {
        String webhookUrl = webhookUrlFactory.create(
                connection.getWorkspaceId(), cipher.decrypt(connection.getWebhookSecret()));
        return jenkinsClient.syncCredentialAndListJobs(
                connection.getJenkinsUrl(), connection.getJenkinsUsername(),
                apiKey(connection), connection.getJenkinsCredentialId(), webhookUrl);
    }

    private JenkinsJobScriptResult inject(JenkinsConnection connection, List<String> jobNames) {
        return jenkinsClient.injectJobs(connection.getJenkinsUrl(), connection.getJenkinsUsername(),
                apiKey(connection), connection.getJenkinsCredentialId(), jobNames);
    }

    private JenkinsJobScriptResult remove(JenkinsConnection connection, List<String> jobNames) {
        return jenkinsClient.removeJobs(connection.getJenkinsUrl(), connection.getJenkinsUsername(),
                apiKey(connection), connection.getJenkinsCredentialId(), jobNames);
    }

    private String apiKey(JenkinsConnection connection) {
        return cipher.decrypt(connection.getEncryptedApiKey());
    }

    /** DB 기록에 있거나 Jenkins에 실제로 주입돼 있는 job 전체. 제거 전건의 대상이다. */
    private List<String> allInjectedOrRecorded(
            Map<String, JobState> actual, Map<String, JenkinsJobInjection> records) {
        Set<String> union = new LinkedHashSet<>(records.keySet());
        actual.values().stream()
                .filter(JobState::injected)
                .map(JobState::name)
                .forEach(union::add);
        return List.copyOf(union);
    }

    private static Map<String, JobState> indexByName(JenkinsJobScriptResult result) {
        return result.jobs().stream().collect(Collectors.toMap(
                JobState::name, Function.identity(), (first, second) -> first, LinkedHashMap::new));
    }

    private Map<String, JenkinsJobInjection> indexRecords(Long workspaceId) {
        return injectionRepository.findByWorkspaceId(workspaceId).stream()
                .collect(Collectors.toMap(JenkinsJobInjection::getJobFullName,
                        Function.identity(), (first, second) -> first, LinkedHashMap::new));
    }

    private JenkinsJobInjection newRecord(Long workspaceId, JobState state) {
        return JenkinsJobInjection.builder()
                .workspaceId(workspaceId)
                .jobFullName(state.name())
                .itemType(state.itemType())
                .build();
    }
}
