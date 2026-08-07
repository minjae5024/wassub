package com.sixmen.backend.integration.jira.service;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.integration.jira.client.JiraApiClient;
import com.sixmen.backend.integration.jira.client.dto.JiraIssuesResponse;
import com.sixmen.backend.integration.jira.client.dto.JiraTransitionsResponse;
import com.sixmen.backend.integration.jira.dto.MyWorkIssueResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * 칸반 카드 드래그에 의한 상태 변경.
 *
 * <p><b>Jira는 상태를 직접 설정할 수 없다.</b> 현재 상태에서 가능한 전이(transition) 중 목표
 * 카테고리로 가는 것을 골라 적용해야 한다. 이 해석이 이 클래스의 핵심이다.
 *
 * <p>칸반은 카테고리 3열(new / indeterminate / done)로만 나누므로, 목표 열에 도달하기만 하면
 * 되고 특정 상태를 지정하지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JiraIssueTransitionService {

    /** 전이 후 카드를 다시 만들 때 쓰는 필드. my-work 카드와 같아야 프론트가 그대로 교체한다. */
    private static final String CARD_FIELDS =
            "summary,status,assignee,priority,duedate,updated,issuelinks";

    private final JiraApiClient apiClient;
    private final JiraBoardAccessGuard accessGuard;
    private final JiraMyWorkService myWorkService;
    private final JiraIssueDetailService issueDetailService;

    /**
     * @param targetStatusCategory {@code new} | {@code indeterminate} | {@code done}
     * @return 전이 후 갱신된 칸반 카드
     */
    public MyWorkIssueResponse moveToCategory(
            Long userId, long boardId, String issueKey, String targetStatusCategory
    ) {
        JiraBoardAccessGuard.BoardAccess access = accessGuard.assertAccessible(userId, boardId);

        JiraIssuesResponse.Issue current = apiClient.issueDetail(userId, issueKey, CARD_FIELDS);
        if (targetStatusCategory.equals(JiraIssueMapper.statusCategoryOf(current))) {
            // 같은 열 안에서의 이동은 바꿀 것이 없다. Jira를 부르지 않는다.
            return MyWorkIssueResponse.from(current);
        }

        String transitionId = resolveTransitionId(userId, issueKey, targetStatusCategory);
        apiClient.applyTransition(userId, issueKey, transitionId);

        // 캐시를 먼저 비워야 아래 재조회가 낡은 값을 다시 담지 않는다.
        myWorkService.evict(userId, boardId);
        issueDetailService.evict(access.workspaceId(), issueKey);

        log.info("Jira 이슈 상태를 변경했습니다: userId={}, issueKey={}, target={}",
                userId, issueKey, targetStatusCategory);
        return MyWorkIssueResponse.from(apiClient.issueDetail(userId, issueKey, CARD_FIELDS));
    }

    /**
     * 목표 카테고리로 가는 전이를 고른다.
     *
     * <p>같은 카테고리로 가는 전이가 여럿이면 <b>첫 번째</b>를 쓴다. 열 단위로만 구분하므로 어느
     * 상태로 가든 목표 열에 도달하면 충분하다.
     *
     * @throws BusinessException 그 열로 갈 수 있는 전이가 없으면 409. 오류가 아니라 워크플로 제약이다
     */
    private String resolveTransitionId(Long userId, String issueKey, String targetStatusCategory) {
        JiraTransitionsResponse transitions = apiClient.availableTransitions(userId, issueKey);

        return transitions.transitionsOrEmpty().stream()
                .filter(transition -> transition.to() != null
                        && transition.to().statusCategory() != null
                        && targetStatusCategory.equals(transition.to().statusCategory().key()))
                .map(JiraTransitionsResponse.Transition::id)
                .filter(id -> id != null && !id.isBlank())
                .findFirst()
                .orElseThrow(() -> {
                    log.info("목표 상태로 가는 전이가 없습니다: issueKey={}, target={}", issueKey, targetStatusCategory);
                    return new BusinessException(HttpStatus.CONFLICT,
                            "Jira 워크플로에서 이 상태로 옮길 수 없습니다.");
                });
    }
}
