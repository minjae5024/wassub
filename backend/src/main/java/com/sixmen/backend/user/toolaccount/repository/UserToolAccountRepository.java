package com.sixmen.backend.user.toolaccount.repository;

import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserToolAccountRepository extends JpaRepository<UserToolAccount, Long> {

    Optional<UserToolAccount> findByProviderAndInstanceIdAndProviderUserId(
            ToolProvider provider, String instanceId, String providerUserId);

    Optional<UserToolAccount> findByUserIdAndProviderAndInstanceId(
            Long userId, ToolProvider provider, String instanceId);

    Optional<UserToolAccount> findByUserIdAndProvider(Long userId, ToolProvider provider);

    List<UserToolAccount> findAllByUserId(Long userId);

    void deleteAllByUserId(Long userId);
}
