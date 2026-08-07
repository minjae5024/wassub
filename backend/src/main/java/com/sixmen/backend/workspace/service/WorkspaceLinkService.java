package com.sixmen.backend.workspace.service;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.workspace.domain.WorkspaceLink;
import com.sixmen.backend.workspace.dto.WorkspaceLinkRequest;
import com.sixmen.backend.workspace.dto.WorkspaceLinkResponse;
import com.sixmen.backend.workspace.repository.WorkspaceLinkRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 워크스페이스 외부 링크 CRUD. 워크스페이스 <b>멤버 전원</b>이 읽고 쓴다.
 *
 * <p>외부 도구 연동이 아니라 팀 공용 config이므로 tool 컨텍스트가 아닌
 * {@link WorkspaceAuthorizationService#requireMember}로 접근을 검증한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WorkspaceLinkService {

    /** 무제한 저장을 막는 안전 상한. */
    private static final int MAX_LINKS = 20;

    private final WorkspaceAuthorizationService authorizationService;
    private final WorkspaceLinkRepository linkRepository;

    public List<WorkspaceLinkResponse> list(Long userId, Long workspaceId) {
        authorizationService.requireMember(userId, workspaceId);
        return linkRepository.findAllByWorkspaceIdOrderBySortOrderAscIdAsc(workspaceId).stream()
                .map(WorkspaceLinkResponse::from)
                .toList();
    }

    @Transactional
    public WorkspaceLinkResponse create(Long userId, Long workspaceId, WorkspaceLinkRequest request) {
        authorizationService.requireMember(userId, workspaceId);
        requireHttpScheme(request.url());
        long count = linkRepository.countByWorkspaceId(workspaceId);
        if (count >= MAX_LINKS) {
            throw new BusinessException(HttpStatus.CONFLICT,
                    "링크는 최대 " + MAX_LINKS + "개까지 저장할 수 있습니다.");
        }
        // 새 링크는 맨 뒤에 붙는다(sortOrder = 현재 개수).
        WorkspaceLink saved = linkRepository.save(
                WorkspaceLink.create(workspaceId, request.label(), request.url(), (int) count));
        return WorkspaceLinkResponse.from(saved);
    }

    @Transactional
    public WorkspaceLinkResponse update(Long userId, Long workspaceId, Long linkId, WorkspaceLinkRequest request) {
        authorizationService.requireMember(userId, workspaceId);
        requireHttpScheme(request.url());
        WorkspaceLink link = requireLink(workspaceId, linkId);
        link.edit(request.label(), request.url());
        return WorkspaceLinkResponse.from(link);
    }

    @Transactional
    public void delete(Long userId, Long workspaceId, Long linkId) {
        authorizationService.requireMember(userId, workspaceId);
        linkRepository.delete(requireLink(workspaceId, linkId));
    }

    @Transactional
    public List<WorkspaceLinkResponse> reorder(Long userId, Long workspaceId, List<Long> orderedIds) {
        authorizationService.requireMember(userId, workspaceId);
        List<WorkspaceLink> links = linkRepository.findAllByWorkspaceIdOrderBySortOrderAscIdAsc(workspaceId);

        Map<Long, Integer> requestedIndex = new HashMap<>();
        for (int i = 0; i < orderedIds.size(); i++) {
            requestedIndex.put(orderedIds.get(i), i);
        }
        // 요청에 포함된 링크는 지정 순서로, 나머지는 기존 순서를 유지한 채 뒤로 밀어 넣는다.
        List<WorkspaceLink> unmentioned = new ArrayList<>();
        for (WorkspaceLink link : links) {
            Integer index = requestedIndex.get(link.getId());
            if (index != null) {
                link.changeOrder(index);
            } else {
                unmentioned.add(link);
            }
        }
        int next = orderedIds.size();
        for (WorkspaceLink link : unmentioned) {
            link.changeOrder(next++);
        }
        return links.stream()
                .sorted(Comparator.comparingInt(WorkspaceLink::getSortOrder).thenComparing(WorkspaceLink::getId))
                .map(WorkspaceLinkResponse::from)
                .toList();
    }

    private WorkspaceLink requireLink(Long workspaceId, Long linkId) {
        WorkspaceLink link = linkRepository.findById(linkId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "링크를 찾을 수 없습니다."));
        // Why: 다른 워크스페이스의 링크 ID로 접근하는 것을 차단한다(존재 여부도 숨겨 404로 통일).
        if (!link.getWorkspaceId().equals(workspaceId)) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "링크를 찾을 수 없습니다.");
        }
        return link;
    }

    /** {@code @URL}은 ftp·javascript 등도 통과시키므로 http/https만 별도로 강제한다(보안). */
    private void requireHttpScheme(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "http 또는 https URL만 저장할 수 있습니다.");
        }
    }
}
