package com.sixmen.backend.user.service;

import com.sixmen.backend.global.exception.InvalidTokenException;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.dto.CurrentUserResponse;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CurrentUserService {

    private final UserRepository userRepository;
    private final UserToolAccountRepository accountRepository;

    /**
     * Returns the signed-in user with the GitLab identity stored at login.
     *
     * <p>Why: 대시보드가 "내 것"을 가려내려면 뷰어의 GitLab 숫자 id가 필요하다. 로그인 시 저장해 둔
     * 값을 그대로 내려주므로 GitLab 호출이 없다. PAT로 {@code GET /api/v4/user}를 부르면 봇 계정이
     * 나오기 때문에 뷰어 식별에 쓸 수 없다.
     */
    @Transactional(readOnly = true)
    public CurrentUserResponse getCurrentUser(Long userId) {
        User user = userRepository.findById(userId).orElseThrow(InvalidTokenException::new);
        Optional<UserToolAccount> account = accountRepository.findByUserIdAndProvider(userId, ToolProvider.GITLAB);

        return new CurrentUserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                account.map(UserToolAccount::getProviderUserId).map(Long::parseLong).orElse(null),
                account.map(UserToolAccount::getUsername).orElse(null),
                account.map(UserToolAccount::getDisplayName).orElse(null),
                account.map(UserToolAccount::getAvatarUrl).orElse(null),
                account.map(UserToolAccount::getInstanceId).orElse(null)
        );
    }
}
