package com.sixmen.backend.workspace.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "workspaces")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Workspace {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private WorkspaceStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    // Why: 워크스페이스 자체의 반 소속. 생성 시점에 1회만 정해지고 이후 안 바뀌므로(재배정
    // 로직 없음), "이 유저의 워크스페이스는 어느 반인가"를 물을 때 신뢰 소스로 쓴다
    // (Mattermost 반별 공지 SSE 라우팅). GitLab 프로젝트명에서 자동 파생되며, 파생 실패 시
    // null(전체공지만 수신).
    @Column(name = "class_number")
    private Integer classNumber;

    // Why: GitLab MR 알림을 게시할 Mattermost 채널명(channel_id 아님 — incoming webhook의
    // channel override가 채널명 기반이다). 아무도 /on을 실행하기 전이면 null이고, 이 경우
    // MR 알림은 조용히 스킵한다(옵트인, flows/gitlab-mr-mattermost-notification.md §1).
    @Column(name = "mattermost_channel_name")
    private String mattermostChannelName;

    /**
     * EC2 수집 에이전트가 메트릭을 전송할 때 쓰는 토큰. 워크스페이스당 1개다.
     *
     * <p>평문으로 저장한다. 이 토큰의 권한은 "이 워크스페이스의 메트릭을 보낸다"
     * 하나뿐이고(읽기는 JWT, 타 워크스페이스 접근·삭제 불가) 유출 시 최대 피해가
     * 그래프에 거짓 데이터가 섞이는 것이라 재발급으로 복구된다. 비교는 타이밍
     * 공격을 피해 {@code MessageDigest.isEqual}로 한다.
     */
    @Column(name = "agent_token", length = 64, unique = true)
    private String agentToken;

    /** 마지막 메트릭 수신 시각. 연결 상태와 설치 여부를 이 값 하나로 판정한다. */
    @Column(name = "agent_last_seen_at")
    private Instant agentLastSeenAt;

    /**
     * 실행 중인 컨테이너 목록. 시계열로 쌓지 않고 최신 스냅샷만 덮어쓴다 — 거의
     * 변하지 않는 값이어서 매 샘플 저장하면 같은 내용이 반복 적재된다.
     *
     * <p>컨테이너 수와 필드가 가변이라 컬럼으로 펼치지 않는다.
     *
     * <p>Why: {@code columnDefinition = "jsonb"}를 쓰지 않는다. H2는 JSONB 타입을
     * 모르기 때문에(<i>Unknown data type: "JSONB"</i>) 그 순간 테스트 스키마 생성이
     * 통째로 실패하고, 이 엔티티와 무관한 {@code @DataJpaTest}까지 함께 깨진다.
     * {@link SqlTypes#JSON}만 지정하면 Hibernate가 방언별 타입을 고른다 —
     * PostgreSQL은 jsonb, H2는 json이다.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "agent_containers")
    private List<Map<String, Object>> agentContainers;

    /**
     * 호스트 사양·신원(OS, 커널, CPU 모델, 메모리·디스크 총량 등). 컨테이너 스냅샷과
     * 같은 이유로 시계열이 아니라 최신 값만 덮어쓴다 — 거의 변하지 않는다.
     *
     * <p>총량을 저장하는 이유: 메트릭은 퍼센트만 담고 있어서 "디스크 82%"가 얼마나
     * 심각한지 판단할 수 없다. 전체가 20GB인지 500GB인지에 따라 남은 여유가 다르다.
     *
     * <p>jsonb 타입 지정을 {@link SqlTypes#JSON}으로만 하는 이유는 위 {@code
     * agentContainers}와 같다(H2 스키마 생성 실패 회피).
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "agent_host_info")
    private Map<String, Object> agentHostInfo;

    public static Workspace create(String name) {
        return create(name, null);
    }

    public static Workspace create(String name, Integer classNumber) {
        Workspace workspace = new Workspace();
        workspace.name = name;
        workspace.status = WorkspaceStatus.ACTIVE;
        workspace.createdAt = Instant.now();
        workspace.classNumber = classNumber;
        return workspace;
    }

    public void end() {
        this.status = WorkspaceStatus.ENDED;
        this.endedAt = Instant.now();
    }

    public void changeMattermostChannelName(String mattermostChannelName) {
        this.mattermostChannelName = mattermostChannelName;
    }

    public void issueAgentToken(String token) {
        this.agentToken = token;
    }

    /**
     * 메트릭 수신 시 연결 시각과 컨테이너 스냅샷을 함께 갱신한다.
     *
     * <p>containers가 null이면 이전 스냅샷을 유지한다. null은 "컨테이너가 없다"가
     * 아니라 "수집하지 못했다"는 뜻이라(Docker 일시 장애 등) 덮어쓰면 화면의 목록이
     * 통째로 사라진다. Docker 미사용 환경은 빈 배열을 보내므로 구분된다.
     */
    public void recordAgentSample(Instant collectedAt, List<Map<String, Object>> containers,
                                  Map<String, Object> hostInfo) {
        this.agentLastSeenAt = collectedAt;
        if (containers != null) {
            this.agentContainers = containers;
        }
        // containers와 같은 이유로 null이면 유지한다. 구버전 에이전트(0.2.x)는 host를
        // 보내지 않으므로, 덮어쓰면 업그레이드 전까지 화면에서 사양이 사라진다.
        if (hostInfo != null) {
            this.agentHostInfo = hostInfo;
        }
    }
}
