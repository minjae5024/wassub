package com.sixmen.backend.integration.mattermost.pairing.repository;

import com.sixmen.backend.integration.mattermost.pairing.domain.MattermostPairingCode;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MattermostPairingCodeRepository extends JpaRepository<MattermostPairingCode, Long> {

    Optional<MattermostPairingCode> findByUserId(Long userId);

    Optional<MattermostPairingCode> findByCodeHash(String codeHash);

    void deleteByUserId(Long userId);
}
