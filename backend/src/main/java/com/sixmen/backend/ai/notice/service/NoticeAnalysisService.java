package com.sixmen.backend.ai.notice.service;

import com.sixmen.backend.ai.notice.domain.NoticeAnalysis;
import com.sixmen.backend.ai.notice.dto.NoticeAnalysisResponse;
import com.sixmen.backend.ai.notice.dto.NoticeAnalysisResultRequest;
import com.sixmen.backend.ai.notice.event.NoticeSavedEvent;
import com.sixmen.backend.ai.notice.repository.NoticeAnalysisRepository;
import com.sixmen.backend.global.exception.BusinessException;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NoticeAnalysisService {

    private static final String NOT_FOUND_MESSAGE = "공지 분석 이력을 찾을 수 없습니다.";

    private final NoticeAnalysisRepository noticeAnalysisRepository;
    private final ApplicationEventPublisher eventPublisher;

    /** Mattermost 공지 수신 즉시 PENDING으로 저장하고, 커밋 이후 비동기 디스패치를 위한 이벤트를 발행한다. */
    @Transactional
    public Long receiveNotice(String channelId, String channelName, String rawText) {
        NoticeAnalysis notice = NoticeAnalysis.create(channelId, channelName, rawText, Instant.now());
        Long id = noticeAnalysisRepository.save(notice).getId();
        eventPublisher.publishEvent(new NoticeSavedEvent(id));
        return id;
    }

    /**
     * Spring → FastAPI 호출 자체가 실패했을 때 호출한다. {@code @TransactionalEventListener(AFTER_COMMIT)}
     * 리스너(별도 빈)에서 프록시를 거쳐 호출되어야 하며, {@code REQUIRES_NEW}로 독립 트랜잭션을 연다.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markDispatchFailed(Long id) {
        findById(id).markDispatchFailed();
    }

    @Transactional
    public void applyResult(Long id, NoticeAnalysisResultRequest request) {
        NoticeAnalysis notice = findById(id);
        notice.applyResult(
                request.status(),
                request.summary(),
                request.keywords(),
                request.actionRequired(),
                request.deadline(),
                Instant.now()
        );
    }

    public NoticeAnalysisResponse getById(Long id) {
        return NoticeAnalysisResponse.from(findById(id));
    }

    public List<NoticeAnalysisResponse> getByChannelId(String channelId) {
        return noticeAnalysisRepository.findByChannelIdOrderByCreatedAtDesc(channelId).stream()
                .map(NoticeAnalysisResponse::from)
                .toList();
    }

    private NoticeAnalysis findById(Long id) {
        return noticeAnalysisRepository.findById(id)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, NOT_FOUND_MESSAGE));
    }
}
