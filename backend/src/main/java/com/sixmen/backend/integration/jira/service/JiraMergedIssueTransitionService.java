package com.sixmen.backend.integration.jira.service;

import com.sixmen.backend.integration.jira.client.JiraApiClient;
import com.sixmen.backend.integration.jira.client.dto.JiraTransitionsResponse;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * MR이 머지되면 연결된 Jira 이슈를 완료 열로 옮긴다.
 *
 * <p><b>SSE를 여기서 발행하지 않는다.</b> 전이가 성공하면 Jira가 웹훅을 보내고,
 * {@link JiraWebhookReceiver}가 캐시를 비운 뒤 {@code jira.board.updated}를 발행한다. 여기서 직접
 * 발행하면 캐시를 비우지 않은 채 알림만 가서 프론트가 낡은 값을 다시 받는다.
 *
 * <p>{@link JiraIssueTransitionService}(칸반 드래그)와 나누는 이유는 입력이 다르기 때문이다. 그쪽은
 * 로그인 사용자와 boardId로 접근 권한을 확인하지만, 웹훅에는 둘 다 없다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JiraMergedIssueTransitionService {

    /** 목표 열. Jira는 상태를 직접 못 바꾸고 이 카테고리로 가는 전이를 골라 적용해야 한다. */
    private static final String DONE_CATEGORY = "done";

    /**
     * 프로젝트의 Jira 키 규칙(docs/conventions/git.md). prefix가 {@code S15P11A502}로 고정이라
     * 프론트의 범용 패턴({@code [A-Z][A-Z0-9]*-\d+})보다 좁게 잡는다 — 여기서는 표시가 아니라 실제로
     * 이슈를 완료 처리하므로, 커밋 해시나 다른 대문자 토큰을 이슈 키로 오인하면 안 된다.
     */
    private static final Pattern ISSUE_KEY = Pattern.compile("\\bS15P11A502-\\d+\\b");

    private final JiraApiClient apiClient;
    private final WorkspaceMemberRepository memberRepository;

    /**
     * 머지된 MR의 제목·브랜치명에서 Jira 키를 찾아 완료로 옮긴다.
     *
     * <p><b>{@code @Async}인 이유</b>: 웹훅 수신 스레드에서 불린다. 동기로 두면 Jira 왕복(전이 목록
     * 조회 + 적용) 동안 GitLab 웹훅 응답이 묶인다. GitLab은 응답이 늦으면 재전송하고 연속 실패하면
     * 훅을 자동 비활성화하는데, 그러면 대시보드 SSE까지 함께 끊긴다 ({@code AiReviewDispatcher}와 같은 이유).
     *
     * <p>예외를 밖으로 올리지 않는다. Jira 전이 실패는 MR 머지를 되돌릴 이유가 못 된다.
     */
    @Async
    public void transitionToDone(Long workspaceId, Long mrIid, String title, String sourceBranch) {
        String issueKey = extractIssueKey(title, sourceBranch);
        if (issueKey == null) {
            log.info("Jira 자동 전이 건너뜀: reason=이슈 키 없음, workspaceId={}, mrIid={}, title={}, branch={}",
                    workspaceId, mrIid, title, sourceBranch);
            return;
        }

        // 토큰은 사용자별이 아니라 워크스페이스에 1개다(JiraWorkspaceConnectionService#accessContext).
        // userId는 워크스페이스를 찾는 열쇠일 뿐이라 어느 멤버를 넣어도 같은 토큰을 쓴다.
        Long userId = memberRepository.findFirstByWorkspaceId(workspaceId)
                .map(member -> member.getUserId())
                .orElse(null);
        if (userId == null) {
            log.warn("Jira 자동 전이 불가: reason=워크스페이스 멤버 없음, workspaceId={}, issueKey={}",
                    workspaceId, issueKey);
            return;
        }

        // Why: 웹훅 응답(204)은 이 메서드가 시작되기도 전에 나간다. 시작 로그가 없으면 Jira 호출이
        // 지연될 때 "위탁이 안 된 것"과 "진행 중인 것"을 로그로 구분할 수 없다.
        log.info("Jira 자동 전이 시작: issueKey={}, workspaceId={}, mrIid={}", issueKey, workspaceId, mrIid);
        try {
            JiraTransitionsResponse transitions = apiClient.availableTransitions(userId, issueKey);
            JiraTransitionsResponse.Transition done = resolveDoneTransition(transitions);
            if (done == null) {
                // 오류가 아니라 워크플로 제약이다. 현재 상태에서 완료로 가는 경로가 없을 수 있다.
                // Why: 후보를 함께 남긴다 — 이 로그만으로 "워크플로에 경로가 없다"와 "응답 해석이
                // 틀렸다"를 구분할 수 있어야 Jira 보드를 열어보지 않고 원인을 좁힐 수 있다.
                log.info("Jira 자동 전이 건너뜀: reason=완료로 가는 전이 없음, issueKey={}, mrIid={}, 후보={}",
                        issueKey, mrIid, describe(transitions));
                return;
            }
            apiClient.applyTransition(userId, issueKey, done.id());
            log.info("Jira 이슈를 완료로 옮겼습니다: issueKey={}, workspaceId={}, mrIid={}, 전이={}({})",
                    issueKey, workspaceId, mrIid, done.name(), done.id());
        } catch (RuntimeException exception) {
            log.error("Jira 자동 전이에 실패했습니다: issueKey={}, workspaceId={}, mrIid={}",
                    issueKey, workspaceId, mrIid, exception);
        }
    }

    /**
     * 제목을 먼저 보고, 없으면 브랜치명에서 찾는다. 여러 개면 <b>첫 번째</b>만 쓴다 — 프론트가 MR
     * 카드에 대표 키 하나를 보여주는 방식과 같다(gitlab-view-model.ts).
     */
    private String extractIssueKey(String title, String sourceBranch) {
        String fromTitle = firstMatch(title);
        return fromTitle != null ? fromTitle : firstMatch(sourceBranch);
    }

    private String firstMatch(String source) {
        if (source == null) {
            return null;
        }
        Matcher matcher = ISSUE_KEY.matcher(source);
        return matcher.find() ? matcher.group() : null;
    }

    /** 완료 열로 가는 전이 중 첫 번째. 열 단위로만 구분하므로 어느 상태로 가든 충분하다. */
    private JiraTransitionsResponse.Transition resolveDoneTransition(JiraTransitionsResponse transitions) {
        return transitions.transitionsOrEmpty().stream()
                .filter(transition -> transition.id() != null && !transition.id().isBlank())
                .filter(transition -> transition.to() != null
                        && transition.to().statusCategory() != null
                        && DONE_CATEGORY.equals(transition.to().statusCategory().key()))
                .findFirst()
                .orElse(null);
    }

    /** 전이 후보를 {@code 이름(카테고리)} 형태로 요약한다. 진단 로그 전용. */
    private String describe(JiraTransitionsResponse transitions) {
        return transitions.transitionsOrEmpty().stream()
                .map(transition -> transition.name() + "("
                        + (transition.to() == null || transition.to().statusCategory() == null
                                ? "?" : transition.to().statusCategory().key()) + ")")
                .toList()
                .toString();
    }
}
