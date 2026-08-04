package com.sixmen.backend.workspace.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.workspace.domain.WorkspaceLink;
import com.sixmen.backend.workspace.dto.WorkspaceLinkRequest;
import com.sixmen.backend.workspace.dto.WorkspaceLinkResponse;
import com.sixmen.backend.workspace.repository.WorkspaceLinkRepository;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class WorkspaceLinkServiceTest {

    private static final Long USER_ID = 7L;
    private static final Long WS = 10L;

    @Mock
    private WorkspaceAuthorizationService authorizationService;
    @Mock
    private WorkspaceLinkRepository linkRepository;

    @InjectMocks
    private WorkspaceLinkService service;

    private WorkspaceLink link(Long id, Long workspaceId, int sortOrder) {
        WorkspaceLink l = WorkspaceLink.create(workspaceId, "label", "https://a.com", sortOrder);
        ReflectionTestUtils.setField(l, "id", id);
        return l;
    }

    @Test
    @DisplayName("추가: 멤버십 검증 후 맨 뒤 순서로 저장한다")
    void create_appendsAtEnd() {
        when(linkRepository.countByWorkspaceId(WS)).thenReturn(2L);
        when(linkRepository.save(any(WorkspaceLink.class))).thenAnswer(i -> i.getArgument(0));

        WorkspaceLinkResponse res = service.create(USER_ID, WS,
                new WorkspaceLinkRequest("회의록", "https://example.com"));

        verify(authorizationService).requireMember(USER_ID, WS);
        assertThat(res.sortOrder()).isEqualTo(2);
        assertThat(res.url()).isEqualTo("https://example.com");
    }

    @Test
    @DisplayName("추가: 개수 상한(20)을 초과하면 409")
    void create_overCap_throwsConflict() {
        when(linkRepository.countByWorkspaceId(WS)).thenReturn(20L);

        assertThatThrownBy(() -> service.create(USER_ID, WS,
                new WorkspaceLinkRequest("x", "https://example.com")))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getStatus())
                .isEqualTo(HttpStatus.CONFLICT);
        verify(linkRepository, never()).save(any());
    }

    @Test
    @DisplayName("추가: http/https가 아닌 scheme은 400")
    void create_nonHttpScheme_throwsBadRequest() {
        assertThatThrownBy(() -> service.create(USER_ID, WS,
                new WorkspaceLinkRequest("x", "ftp://example.com")))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        verify(linkRepository, never()).save(any());
    }

    @Test
    @DisplayName("수정: 다른 워크스페이스의 링크면 404")
    void update_otherWorkspace_throwsNotFound() {
        when(linkRepository.findById(99L)).thenReturn(java.util.Optional.of(link(99L, 999L, 0)));

        assertThatThrownBy(() -> service.update(USER_ID, WS, 99L,
                new WorkspaceLinkRequest("x", "https://example.com")))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getStatus())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("삭제: 소속 링크를 삭제한다")
    void delete_removesLink() {
        WorkspaceLink target = link(5L, WS, 0);
        when(linkRepository.findById(5L)).thenReturn(java.util.Optional.of(target));

        service.delete(USER_ID, WS, 5L);

        verify(authorizationService).requireMember(USER_ID, WS);
        verify(linkRepository).delete(target);
    }

    @Test
    @DisplayName("재정렬: 요청 순서대로 sortOrder를 부여하고, 누락된 링크는 뒤로 민다")
    void reorder_assignsRequestedOrder() {
        WorkspaceLink a = link(1L, WS, 0);
        WorkspaceLink b = link(2L, WS, 1);
        WorkspaceLink c = link(3L, WS, 2);
        when(linkRepository.findAllByWorkspaceIdOrderBySortOrderAscIdAsc(WS))
                .thenReturn(new java.util.ArrayList<>(List.of(a, b, c)));

        // 요청: [3, 1] → c=0, a=1, (b는 누락 → 뒤로) b=2
        List<WorkspaceLinkResponse> res = service.reorder(USER_ID, WS, List.of(3L, 1L));

        assertThat(res).extracting(WorkspaceLinkResponse::id).containsExactly(3L, 1L, 2L);
        assertThat(res).extracting(WorkspaceLinkResponse::sortOrder).containsExactly(0, 1, 2);
    }
}
