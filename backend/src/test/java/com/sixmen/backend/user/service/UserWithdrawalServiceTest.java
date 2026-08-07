package com.sixmen.backend.user.service;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.auth.service.AuthService;
import com.sixmen.backend.workspace.service.WorkspaceDeletionService;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;

@ExtendWith(MockitoExtension.class)
class UserWithdrawalServiceTest {

    private static final Long USER_ID = 20L;

    @Mock
    private WorkspaceDeletionService deletionService;
    @Mock
    private UserDataEraser userDataEraser;
    @Mock
    private StringRedisTemplate redis;

    @InjectMocks
    private UserWithdrawalService service;

    @Nested
    @DisplayName("OWNER 워크스페이스 보유 시")
    class WithOwnedWorkspace {

        @Test
        @DisplayName("소유 워크스페이스를 모두 삭제한 뒤 사용자 데이터를 지운다")
        void withdraw_ownsWorkspaces_cascadesThenErasesUser() {
            when(deletionService.ownedWorkspaceIds(USER_ID)).thenReturn(List.of(10L, 11L));

            service.withdraw(USER_ID);

            InOrder order = inOrder(deletionService, userDataEraser, redis);
            order.verify(deletionService).delete(USER_ID, 10L);
            order.verify(deletionService).delete(USER_ID, 11L);
            order.verify(userDataEraser).erase(USER_ID);
            order.verify(redis).delete(AuthService.REFRESH_KEY_PREFIX + USER_ID);
        }
    }

    @Nested
    @DisplayName("MEMBER 권한만 보유 시")
    class WithoutOwnedWorkspace {

        @Test
        @DisplayName("워크스페이스 삭제 없이 사용자 데이터와 Refresh Token을 지운다")
        void withdraw_memberOnly_erasesUserAndRefreshToken() {
            when(deletionService.ownedWorkspaceIds(USER_ID)).thenReturn(List.of());

            service.withdraw(USER_ID);

            verify(deletionService, never()).delete(anyLong(), anyLong());
            verify(userDataEraser).erase(USER_ID);
            verify(redis).delete(AuthService.REFRESH_KEY_PREFIX + USER_ID);
        }
    }
}
