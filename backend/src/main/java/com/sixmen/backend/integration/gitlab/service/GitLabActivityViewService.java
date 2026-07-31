package com.sixmen.backend.integration.gitlab.service;

import com.sixmen.backend.integration.gitlab.client.GitLabProjectDashboardClient;
import com.sixmen.backend.integration.gitlab.client.GitLabProjectDashboardClient.GitLabMemberRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabProjectDashboardClient.GitLabProjectEventRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabPageResult;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabActivityActionCountResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabActivityContributorResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabActivityDailyCountResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabActivityMemberResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabActivityResponse;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 활동·팀원 화면을 조립한다. GitLab 호출은 이벤트 목록 1회 + 멤버 목록 1회다.
 *
 * <p>두 블록을 한 엔드포인트에 담는 이유: 멤버별 활동량이 이벤트 표본을 필요로 하고 봇 판정을 두
 * 블록이 공유한다. 나누면 이벤트를 두 번 부르거나 활동량을 포기해야 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GitLabActivityViewService {

    /**
     * 이벤트는 표본이다. 실측(2026-07-28) 전체 530건으로 27페이지라 전량 순회가 비싸고, 활동 추이는
     * 최근 14일만 보므로 전량이 불필요하다. 응답에 {@code sampleSize}·{@code totalCount}를 함께 담아
     * 클라이언트가 "최근 N건 기준"으로 표시하게 한다.
     */
    private static final int EVENT_PAGE_SIZE = 100;

    /** 멤버는 실측 14명이라 한 페이지로 전부 받는다. */
    private static final int MEMBER_PAGE_SIZE = 100;

    /** 활동 추이 구간. 화면의 스파크라인과 같은 길이다. */
    private static final int TREND_DAYS = 14;

    /** 기여자·액션 목록 길이. 화면이 요약이므로 전부 나열하지 않는다. */
    private static final int CONTRIBUTOR_LIMIT = 8;
    private static final int ACTION_LIMIT = 6;

    private static final String UNKNOWN_ACTION = "unknown";

    /**
     * Why: PAT를 발급할 때마다 GitLab이 만드는 봇 계정. 실측(2026-07-28) 멤버 14명 중 8명이 봇이었다.
     *
     * <p>{@code name}이 {@code ****}인지 보는 방식은 쓰지 않는다 — 마스킹은 GitLab의 표시 정책이고
     * 언제든 바뀔 수 있다. 봇 {@code joined} 이벤트에서 {@code name}만 가려지고 {@code username}은
     * 그대로 오는 것을 실측으로 확인했으므로 username 패턴이 안정적인 판정 기준이다.
     */
    private static final Pattern BOT_USERNAME = Pattern.compile("^project_\\d+_bot");

    /**
     * Why: GitLab이 주는 시각은 UTC다. UTC 기준으로 날짜를 자르면 한국 시간과 하루가 어긋나므로
     * 반드시 변환한 뒤 날짜만 취한다. {@code JiraWidgetService}와 같은 기준이다.
     */
    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    private final WorkspaceGitLabContextService contextService;
    private final GitLabProjectDashboardClient client;
    private final UserToolAccountRepository accountRepository;

    /**
     * 활동 추이와 팀원 목록을 반환한다.
     */
    public GitLabActivityResponse activity(Long userId, Long workspaceId) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        Long viewerId = viewerGitLabUserId(userId);

        GitLabPageResult<GitLabProjectEventRecord> events = client.events(
                context.accessToken(),
                context.projectId(),
                null,
                null,
                null,
                null,
                null,
                1,
                EVENT_PAGE_SIZE
        );
        GitLabPageResult<GitLabMemberRecord> members = client.members(
                context.accessToken(),
                context.projectId(),
                1,
                MEMBER_PAGE_SIZE
        );

        List<GitLabActivityContributorResponse> contributors = contributors(events.content());
        Map<String, Integer> eventCountByUsername = new LinkedHashMap<>();
        for (GitLabActivityContributorResponse contributor : contributors) {
            eventCountByUsername.put(contributor.username(), contributor.eventCount());
        }

        List<GitLabMemberRecord> people = members.content().stream()
                .filter(member -> !isBot(member.username()))
                .toList();

        return new GitLabActivityResponse(
                dailyCounts(events.content()),
                contributors.stream().limit(CONTRIBUTOR_LIMIT).toList(),
                byAction(events.content()),
                events.content().size(),
                events.totalElements(),
                people.stream()
                        .map(member -> toMember(member, eventCountByUsername, viewerId))
                        .toList(),
                members.content().size() - people.size()
        );
    }

    /**
     * Why: 대시보드는 워크스페이스 공용 PAT(봇)로 GitLab을 부른다(ADR-0007). GitLab에 물으면 봇이
     * 답하므로 "요청한 사람이 GitLab에서 누구인지"는 로그인 때 저장한 DB 값에서 읽는다.
     *
     * <p>GitLab 계정이 없으면 null이고 이때 {@code viewer}는 전원 false다.
     */
    private Long viewerGitLabUserId(Long userId) {
        return accountRepository.findByUserIdAndProvider(userId, ToolProvider.GITLAB)
                .map(UserToolAccount::getProviderUserId)
                .map(Long::parseLong)
                .orElse(null);
    }

    /**
     * 최근 {@value #TREND_DAYS}일의 날짜별 이벤트 수. 활동이 없는 날도 0으로 채워 날짜가 연속이다 —
     * 클라이언트가 빈 날을 채우지 않아도 그래프의 가로축이 고르다.
     *
     * <p>표본 밖(14일보다 오래된) 이벤트는 버린다. 표본이 최근 100건이라 구간을 넘어서는 이벤트가
     * 섞여 있을 수 있다.
     */
    private List<GitLabActivityDailyCountResponse> dailyCounts(List<GitLabProjectEventRecord> events) {
        LocalDate today = LocalDate.now(ZONE);
        Map<LocalDate, Integer> buckets = new LinkedHashMap<>();
        for (int offset = TREND_DAYS - 1; offset >= 0; offset--) {
            buckets.put(today.minusDays(offset), 0);
        }

        for (GitLabProjectEventRecord event : events) {
            if (event.createdAt() == null) {
                continue;
            }
            LocalDate date = event.createdAt().atZone(ZONE).toLocalDate();
            buckets.computeIfPresent(date, (key, count) -> count + 1);
        }

        return buckets.entrySet().stream()
                .map(entry -> new GitLabActivityDailyCountResponse(entry.getKey(), entry.getValue()))
                .toList();
    }

    /**
     * 이벤트로 기여자를 집계한다. 이벤트 수 많은 순으로 정렬한다.
     *
     * <p>Why: 봇을 멤버 목록과 같은 기준으로 제외한다. PAT 발급 시 생기는 {@code joined} 이벤트가 봇
     * author로 들어오는데 실측에서 {@code name}만 {@code ****}로 가려지고 {@code username}은 그대로
     * 왔다 — username 존재 여부로 걸러지지 않아 봇이 기여자 목록에 활동 1건으로 나타난다.
     */
    private List<GitLabActivityContributorResponse> contributors(List<GitLabProjectEventRecord> events) {
        Map<String, int[]> countsByUsername = new LinkedHashMap<>();
        Map<String, GitLabProjectEventRecord> firstEventByUsername = new LinkedHashMap<>();

        for (GitLabProjectEventRecord event : events) {
            if (event.author() == null) {
                continue;
            }
            String username = event.author().username();
            if (username == null || isBot(username)) {
                continue;
            }
            int[] counts = countsByUsername.computeIfAbsent(username, key -> new int[2]);
            counts[0]++;
            counts[1] += pushedCommitCount(event);
            firstEventByUsername.putIfAbsent(username, event);
        }

        List<GitLabActivityContributorResponse> contributors = new ArrayList<>();
        countsByUsername.forEach((username, counts) -> {
            GitLabProjectEventRecord source = firstEventByUsername.get(username);
            contributors.add(new GitLabActivityContributorResponse(
                    username,
                    source.author().name(),
                    source.author().avatarUrl(),
                    counts[0],
                    counts[1]
            ));
        });

        contributors.sort(Comparator
                .comparingInt(GitLabActivityContributorResponse::eventCount).reversed());
        return List.copyOf(contributors);
    }

    /** 액션 종류별 건수. 많은 순으로 정렬한다. */
    private List<GitLabActivityActionCountResponse> byAction(List<GitLabProjectEventRecord> events) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (GitLabProjectEventRecord event : events) {
            String action = event.actionName() == null ? UNKNOWN_ACTION : event.actionName();
            counts.merge(action, 1, Integer::sum);
        }
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(ACTION_LIMIT)
                .map(entry -> new GitLabActivityActionCountResponse(entry.getKey(), entry.getValue()))
                .toList();
    }

    private GitLabActivityMemberResponse toMember(
            GitLabMemberRecord member,
            Map<String, Integer> eventCountByUsername,
            Long viewerId
    ) {
        return new GitLabActivityMemberResponse(
                member.userId(),
                member.username(),
                member.name(),
                member.avatarUrl(),
                member.accessLevel(),
                blankToNull(member.accessLevelDescription()),
                eventCountByUsername.getOrDefault(member.username(), 0),
                viewerId != null && viewerId.equals(member.userId())
        );
    }

    private int pushedCommitCount(GitLabProjectEventRecord event) {
        if (event.pushData() == null || event.pushData().commitCount() == null) {
            return 0;
        }
        return event.pushData().commitCount();
    }

    /** Why: GitLab이 빈 문자열을 주는 경우가 있어 클라이언트가 null 하나만 보게 정리한다. */
    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private boolean isBot(String username) {
        return username != null && BOT_USERNAME.matcher(username).find();
    }
}
