package com.sixmen.backend.integration.notion.service;

import com.sixmen.backend.integration.notion.client.NotionTokenExchangeResult;
import com.sixmen.backend.integration.notion.domain.NotionConnection;
import com.sixmen.backend.integration.notion.repository.NotionConnectionRepository;
import com.sixmen.backend.integration.notion.security.NotionTokenCipher;
import com.sixmen.backend.integration.notion.security.NotionTokenPurpose;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import org.springframework.transaction.annotation.Transactional;

/** token 교환 결과를 즉시 암호화하고 팀별 Notion 연결을 생성하거나 갱신한다. */
public class NotionConnectionService {

    private final NotionConnectionRepository repository;
    private final NotionTokenCipher tokenCipher;
    private final NotionWorkspaceResourceResetService resourceResetService;
    private final Clock clock;

    public NotionConnectionService(
            NotionConnectionRepository repository,
            NotionTokenCipher tokenCipher,
            NotionWorkspaceResourceResetService resourceResetService,
            Clock clock
    ) {
        this.repository = Objects.requireNonNull(repository, "repository는 필수입니다.");
        this.tokenCipher = Objects.requireNonNull(tokenCipher, "tokenCipher는 필수입니다.");
        this.resourceResetService = Objects.requireNonNull(
                resourceResetService, "resourceResetService는 필수입니다.");
        this.clock = Objects.requireNonNull(clock, "clock은 필수입니다.");
    }

    /** 암호화와 upsert를 한 트랜잭션에 묶어 메타데이터와 token이 서로 다른 연결 상태로 남지 않게 한다. */
    @Transactional
    public NotionConnection saveOrUpdate(Long serviceWorkspaceId, NotionTokenExchangeResult tokenResult) {
        Objects.requireNonNull(tokenResult, "tokenResult는 필수입니다.");
        try {
            String accessCiphertext = tokenCipher.encrypt(
                    tokenResult.accessToken(), NotionTokenPurpose.ACCESS_TOKEN);
            String refreshCiphertext = tokenResult.supportsRefresh()
                    ? tokenCipher.encrypt(tokenResult.refreshToken(), NotionTokenPurpose.REFRESH_TOKEN)
                    : null;
            Instant now = clock.instant();

            NotionConnection connection = repository.findByServiceWorkspaceIdForUpdate(serviceWorkspaceId)
                    .map(existing -> reconnectAfterResourceResetWhenNeeded(
                            existing, tokenResult, accessCiphertext, refreshCiphertext, now))
                    .orElseGet(() -> create(
                            serviceWorkspaceId, tokenResult, accessCiphertext, refreshCiphertext, now));
            return repository.save(connection);
        } catch (NotionConnectionSaveException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new NotionConnectionSaveException(exception);
        }
    }

    /** 신규 연결 Entity에는 암호문과 provider 메타데이터만 전달한다. */
    private NotionConnection create(
            Long serviceWorkspaceId,
            NotionTokenExchangeResult result,
            String accessCiphertext,
            String refreshCiphertext,
            Instant now
    ) {
        return NotionConnection.create(serviceWorkspaceId, result.workspaceId(), result.workspaceName(),
                result.workspaceIcon(), result.botId(), result.owner().userId(), result.tokenType(),
                accessCiphertext, refreshCiphertext, result.duplicatedTemplateId(), now);
    }

    /** 기존 연결을 같은 행에서 갱신해 사용자당 하나의 연결이라는 비즈니스 규칙을 유지한다. */
    private NotionConnection reconnect(
            NotionConnection connection,
            NotionTokenExchangeResult result,
            String accessCiphertext,
            String refreshCiphertext,
            Instant now
    ) {
        connection.reconnect(result.workspaceId(), result.workspaceName(), result.workspaceIcon(), result.botId(),
                result.owner().userId(), result.tokenType(), accessCiphertext, refreshCiphertext,
                result.duplicatedTemplateId(), now);
        return connection;
    }

    /** provider Workspace가 달라진 경우에만 이전 외부 resource 상태를 먼저 제거하고 연결을 교체한다. */
    private NotionConnection reconnectAfterResourceResetWhenNeeded(
            NotionConnection connection,
            NotionTokenExchangeResult result,
            String accessCiphertext,
            String refreshCiphertext,
            Instant now
    ) {
        if (!connection.getWorkspaceId().equals(result.workspaceId())) {
            resourceResetService.reset(connection.getServiceWorkspaceId());
        }
        return reconnect(connection, result, accessCiphertext, refreshCiphertext, now);
    }
}
