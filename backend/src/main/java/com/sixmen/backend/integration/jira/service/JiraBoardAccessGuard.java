package com.sixmen.backend.integration.jira.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.sixmen.backend.integration.jira.cache.SingleFlightCache;
import com.sixmen.backend.integration.jira.client.JiraApiClient;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 요청자가 그 보드를 볼 수 있는지 확인한다. <b>캐시를 읽기 전에 반드시 호출한다.</b>
 *
 * <p>위젯 캐시는 boardId 단위라 사용자 간에 공유된다. 확인 없이 내려주면, 캐시가 채워져 있는
 * 동안 <b>권한 없는 사용자도 남의 보드 데이터를 받게 된다</b> — 캐시가 없을 때는 요청자 토큰으로
 * 호출해 403이 나던 것이, 캐시 히트만으로 통과해 버린다.
 *
 * <p>확인 결과는 사용자별로 짧게 캐시한다. 권한이 회수돼도 이 TTL 동안은 통과하므로 길게 잡지
 * 않는다. 실패는 캐시하지 않으므로(단일 비행 캐시의 규칙) 권한이 생기면 즉시 반영된다.
 *
 * <p>위젯·내 작업·상태 변경이 모두 같은 확인을 거쳐야 하므로 별도 컴포넌트로 둔다.
 */
@Component
@RequiredArgsConstructor
public class JiraBoardAccessGuard {

    /**
     * 보드 접근 권한 확인 결과의 수명.
     *
     * <p>권한이 회수돼도 이 시간만큼은 통과하므로 짧게 잡는다. 반대로 너무 짧으면 위젯 호출마다
     * Jira 확인 요청이 붙는다.
     */
    private static final Duration ACCESS_TTL = Duration.ofMinutes(15);

    private final JiraApiClient apiClient;
    private final SingleFlightCache cache;

    /**
     * <b>확인 결과로 projectKey를 함께 담아 둔다.</b> 같은 {@code board/{id}} 응답에서 나오는
     * 값이라, 활동 피드가 필요로 하는 boardId→projectKey 변환을 위해 따로 호출할 이유가 없다.
     *
     * @return 보드가 속한 프로젝트 키. 프로젝트 정보가 없으면 null
     */
    public String assertAccessible(Long userId, long boardId) {
        // 캐시는 null을 "값 없음"과 구분하지 못하므로 빈 문자열로 저장하고 여기서 되돌린다.
        String projectKey = cache.getOrLoad(
                "jira:access:" + userId + ":" + boardId, ACCESS_TTL, new TypeReference<String>() {
                },
                () -> {
                    // 볼 수 없는 보드면 여기서 403/404가 그대로 올라간다.
                    var location = apiClient.board(userId, boardId).location();
                    return location == null || location.projectKey() == null ? "" : location.projectKey();
                });
        return projectKey == null || projectKey.isEmpty() ? null : projectKey;
    }
}
