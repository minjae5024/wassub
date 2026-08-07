package com.sixmen.backend.user.service;

import com.sixmen.backend.auth.service.AuthService;
import com.sixmen.backend.workspace.service.WorkspaceDeletionService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * 회원 탈퇴 시 사용자에 연결된 데이터와 민감 정보를 정리하는 서비스.
 *
 * <p>사용자가 OWNER인 워크스페이스는 먼저 통째로 삭제한다(외부 자원 회수 포함). GitLab PAT·웹훅과
 * 도구 연동 토큰이 OWNER에 종속돼 있어, OWNER가 사라지면 남은 팀원이 정리할 수 없기 때문이다.
 *
 * <p><b>트랜잭션으로 감싸지 않는다.</b> cascade 삭제가 GitLab/Jira/Notion 외부 API를 호출하므로,
 * 순수 DB 삭제는 {@link UserDataEraser}(트랜잭션)에 위임하고 여기서는 조합만 한다.
 */
@Service
@RequiredArgsConstructor
public class UserWithdrawalService {

    private final WorkspaceDeletionService deletionService;
    private final UserDataEraser userDataEraser;
    private final StringRedisTemplate redis;

    /**
     * 사용자를 탈퇴 처리한다. OWNER인 워크스페이스가 있으면 함께 삭제한다.
     *
     * @param userId 탈퇴할 사용자 ID
     */
    public void withdraw(Long userId) {
        List<Long> ownedWorkspaceIds = deletionService.ownedWorkspaceIds(userId);
        for (Long workspaceId : ownedWorkspaceIds) {
            // 각 워크스페이스 삭제는 외부 자원 회수 + 자체 트랜잭션 삭제를 스스로 수행한다.
            deletionService.delete(userId, workspaceId);
        }

        userDataEraser.erase(userId);
        redis.delete(AuthService.REFRESH_KEY_PREFIX + userId);
    }
}
