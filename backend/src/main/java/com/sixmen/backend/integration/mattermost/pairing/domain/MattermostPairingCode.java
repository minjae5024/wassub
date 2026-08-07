package com.sixmen.backend.integration.mattermost.pairing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Mattermost user_id ↔ 내부 User 매핑용 1회용 페어링 코드. 조회용 해시(단방향)만 저장한다 —
 * 평문은 발급 시점에 한 번만 응답으로 보여주고 서버에는 남기지 않는다(GitHub PAT류 패턴).
 * 사용자당 최대 1행이며, 재발급은 기존 행을 대체한다.
 */
@Entity
@Table(name = "mattermost_pairing_codes", uniqueConstraints = {
        @UniqueConstraint(name = "uk_mattermost_pairing_code_user", columnNames = {"user_id"}),
        @UniqueConstraint(name = "uk_mattermost_pairing_code_hash", columnNames = {"code_hash"})
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MattermostPairingCode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "code_hash", nullable = false)
    private String codeHash;

    public static MattermostPairingCode issue(Long userId, String codeHash) {
        MattermostPairingCode code = new MattermostPairingCode();
        code.userId = userId;
        code.codeHash = codeHash;
        return code;
    }

    public void reissue(String codeHash) {
        this.codeHash = codeHash;
    }
}
