package com.sixmen.backend.workspace.service;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.notification.event.PollUpdated;
import com.sixmen.backend.notification.eventbus.DashboardEventBus;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import com.sixmen.backend.workspace.domain.Poll;
import com.sixmen.backend.workspace.domain.PollOption;
import com.sixmen.backend.workspace.domain.PollVote;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.domain.WorkspaceRole;
import com.sixmen.backend.workspace.dto.PollCreateRequest;
import com.sixmen.backend.workspace.dto.PollDetailResponse;
import com.sixmen.backend.workspace.dto.PollListResponse;
import com.sixmen.backend.workspace.dto.PollOptionResult;
import com.sixmen.backend.workspace.dto.PollSummaryResponse;
import com.sixmen.backend.workspace.dto.PollVoteRequest;
import com.sixmen.backend.workspace.repository.PollOptionRepository;
import com.sixmen.backend.workspace.repository.PollRepository;
import com.sixmen.backend.workspace.repository.PollVoteRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 워크스페이스 팀 투표 CRUD + 투표. 워크스페이스 <b>멤버 전원</b>이 조회·생성·투표하고, 삭제는
 * <b>생성자 또는 OWNER</b>만 한다.
 *
 * <p>외부 도구 연동이 아니라 팀 공용 config이므로 tool 컨텍스트가 아닌
 * {@link WorkspaceAuthorizationService#requireMember}로 접근을 검증한다. 변경 시 {@link PollUpdated}를
 * 발행해 SSE로 팀에 즉시 알린다(집계 실시간 갱신).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PollService {

    private final WorkspaceAuthorizationService authorizationService;
    private final PollRepository pollRepository;
    private final PollOptionRepository optionRepository;
    private final PollVoteRepository voteRepository;
    private final UserRepository userRepository;
    private final UserToolAccountRepository toolAccountRepository;
    private final DashboardEventBus eventBus;

    /** 종료된 '결과'와 진행 중 투표로 분리해 반환한다. */
    public PollListResponse list(Long userId, Long workspaceId) {
        authorizationService.requireMember(userId, workspaceId);
        Instant now = Instant.now();

        List<Poll> polls = pollRepository.findAllByWorkspaceIdOrderByClosesAtDesc(workspaceId);
        if (polls.isEmpty()) {
            return new PollListResponse(List.of(), List.of());
        }

        List<Long> pollIds = polls.stream().map(Poll::getId).toList();
        Map<Long, Set<Long>> votersByPoll = new HashMap<>();
        for (PollVote vote : voteRepository.findAllByPollIdIn(pollIds)) {
            votersByPoll.computeIfAbsent(vote.getPollId(), key -> new HashSet<>()).add(vote.getUserId());
        }

        List<PollSummaryResponse> results = new ArrayList<>();
        List<PollSummaryResponse> ongoing = new ArrayList<>();
        for (Poll poll : polls) {
            Set<Long> voters = votersByPoll.getOrDefault(poll.getId(), Set.of());
            PollSummaryResponse summary = new PollSummaryResponse(
                    poll.getId(), poll.getTitle(), poll.isMultiSelect(), poll.isAnonymous(),
                    poll.getClosesAt(), poll.isClosed(now), voters.size(), voters.contains(userId));
            (poll.isClosed(now) ? results : ongoing).add(summary);
        }
        // polls는 종료 시각 내림차순. 진행 중은 종료 임박순(오름차순)으로 뒤집는다.
        Collections.reverse(ongoing);
        return new PollListResponse(results, ongoing);
    }

    public PollDetailResponse detail(Long userId, Long workspaceId, Long pollId) {
        authorizationService.requireMember(userId, workspaceId);
        Poll poll = requirePoll(workspaceId, pollId);
        return buildDetail(userId, poll, Instant.now());
    }

    @Transactional
    public PollDetailResponse create(Long userId, Long workspaceId, PollCreateRequest request) {
        authorizationService.requireMember(userId, workspaceId);
        Poll poll = pollRepository.save(Poll.create(
                workspaceId, userId, request.title(),
                request.multiSelect(), request.anonymous(), request.closesAt()));

        List<String> options = request.options();
        for (int i = 0; i < options.size(); i++) {
            optionRepository.save(PollOption.create(poll.getId(), options.get(i), i));
        }

        publish(workspaceId, poll.getId(), "created");
        return buildDetail(userId, poll, Instant.now());
    }

    /** 투표(재투표 포함). 기존 표를 지우고 새 선택으로 교체한다. */
    @Transactional
    public PollDetailResponse vote(Long userId, Long workspaceId, Long pollId, PollVoteRequest request) {
        authorizationService.requireMember(userId, workspaceId);
        Poll poll = requirePoll(workspaceId, pollId);
        Instant now = Instant.now();
        if (poll.isClosed(now)) {
            throw new BusinessException(HttpStatus.CONFLICT, "종료된 투표입니다.");
        }

        List<Long> optionIds = request.optionIds().stream().distinct().toList();
        if (!poll.isMultiSelect() && optionIds.size() > 1) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "이 투표는 한 개만 선택할 수 있습니다.");
        }
        Set<Long> pollOptionIds = optionRepository.findAllByPollIdOrderBySortOrderAscIdAsc(pollId).stream()
                .map(PollOption::getId).collect(Collectors.toSet());
        if (!pollOptionIds.containsAll(optionIds)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "이 투표의 항목이 아닙니다.");
        }

        voteRepository.deleteAllByPollIdAndUserId(pollId, userId);
        for (Long optionId : optionIds) {
            voteRepository.save(PollVote.create(pollId, optionId, userId));
        }

        publish(workspaceId, pollId, "voted");
        return buildDetail(userId, poll, now);
    }

    @Transactional
    public void delete(Long userId, Long workspaceId, Long pollId) {
        WorkspaceMember member = authorizationService.requireMember(userId, workspaceId);
        Poll poll = requirePoll(workspaceId, pollId);
        if (!poll.isCreatedBy(userId) && member.getRole() != WorkspaceRole.OWNER) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "투표는 생성자 또는 OWNER만 삭제할 수 있습니다.");
        }
        voteRepository.deleteAllByPollId(pollId);
        optionRepository.deleteAllByPollId(pollId);
        pollRepository.delete(poll);
        publish(workspaceId, pollId, "deleted");
    }

    private Poll requirePoll(Long workspaceId, Long pollId) {
        Poll poll = pollRepository.findById(pollId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "투표를 찾을 수 없습니다."));
        // Why: 다른 워크스페이스의 투표 ID 접근을 차단한다(존재 여부도 숨겨 404로 통일).
        if (!poll.getWorkspaceId().equals(workspaceId)) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "투표를 찾을 수 없습니다.");
        }
        return poll;
    }

    private PollDetailResponse buildDetail(Long userId, Poll poll, Instant now) {
        List<PollOption> options = optionRepository.findAllByPollIdOrderBySortOrderAscIdAsc(poll.getId());
        List<PollVote> votes = voteRepository.findAllByPollId(poll.getId());

        Map<Long, List<Long>> voterIdsByOption = new LinkedHashMap<>();
        List<Long> mySelectedOptionIds = new ArrayList<>();
        for (PollVote vote : votes) {
            voterIdsByOption.computeIfAbsent(vote.getOptionId(), key -> new ArrayList<>()).add(vote.getUserId());
            if (vote.getUserId().equals(userId)) {
                mySelectedOptionIds.add(vote.getOptionId());
            }
        }

        // 비익명일 때만 표시명을 조회한다. 익명이면 이름을 응답에 싣지 않는다.
        Map<Long, String> nameByUserId = poll.isAnonymous()
                ? Map.of()
                : voterDisplayNames(votes.stream().map(PollVote::getUserId).distinct().toList());

        List<PollOptionResult> optionResults = options.stream()
                .map(option -> {
                    List<Long> voterIds = voterIdsByOption.getOrDefault(option.getId(), List.of());
                    List<String> voters = poll.isAnonymous() ? List.of()
                            : voterIds.stream().map(id -> nameByUserId.getOrDefault(id, "알 수 없음")).toList();
                    return new PollOptionResult(option.getId(), option.getContent(), voterIds.size(), voters);
                })
                .toList();

        return new PollDetailResponse(poll.getId(), poll.getTitle(), poll.isMultiSelect(),
                poll.isAnonymous(), poll.getClosesAt(), poll.isClosed(now), poll.getCreatorUserId(),
                optionResults, mySelectedOptionIds);
    }

    /**
     * 투표자 표시명. GitLab 도구 계정의 {@code display_name}을 우선 쓰고, 없으면(계정 없음·값 없음)
     * {@code users.name}으로 보완한다.
     */
    private Map<Long, String> voterDisplayNames(List<Long> userIds) {
        Map<Long, String> nameByUserId = new HashMap<>();
        userRepository.findAllById(userIds)
                .forEach(user -> nameByUserId.put(user.getId(), user.getName()));
        toolAccountRepository.findAllByUserIdInAndProvider(userIds, ToolProvider.GITLAB).stream()
                .filter(account -> account.getDisplayName() != null && !account.getDisplayName().isBlank())
                .forEach(account -> nameByUserId.put(account.getUserId(), account.getDisplayName()));
        return nameByUserId;
    }

    private void publish(Long workspaceId, Long pollId, String action) {
        eventBus.publish(new PollUpdated(workspaceId, pollId, action, Instant.now()));
    }
}
