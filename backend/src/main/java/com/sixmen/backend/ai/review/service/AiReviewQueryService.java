package com.sixmen.backend.ai.review.service;

import com.sixmen.backend.ai.review.domain.AiReviewJob;
import com.sixmen.backend.ai.review.dto.AiReviewResponse;
import com.sixmen.backend.ai.review.repository.AiReviewJobRepository;
import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 프런트용 AI 리뷰 조회. 내부 API(②③)와 달리 <b>JWT + 멤버십</b>으로 보호된다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AiReviewQueryService {

    private static final String NOT_FOUND_MESSAGE = "AI 리뷰를 찾을 수 없습니다.";

    private final AiReviewJobRepository repository;
    private final WorkspaceMemberRepository memberRepository;

    public AiReviewResponse getByJobId(Long userId, Long workspaceId, String jobId) {
        if (!memberRepository.existsByWorkspaceIdAndUserId(workspaceId, userId)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "워크스페이스 멤버가 아닙니다.");
        }
        AiReviewJob job = repository.findByJobId(jobId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, NOT_FOUND_MESSAGE));
        // Why: 404로 숨긴다. 403이면 jobId를 바꿔가며 다른 워크스페이스에 어떤 리뷰가 있는지 알아낼 수 있다.
        if (!job.getWorkspaceId().equals(workspaceId)) {
            throw new BusinessException(HttpStatus.NOT_FOUND, NOT_FOUND_MESSAGE);
        }
        return AiReviewResponse.from(job);
    }
}
