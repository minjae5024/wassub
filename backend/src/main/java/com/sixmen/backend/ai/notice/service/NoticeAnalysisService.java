package com.sixmen.backend.ai.notice.service;

import com.sixmen.backend.ai.notice.domain.NoticeAnalysis;
import com.sixmen.backend.ai.notice.dto.NoticeAnalysisResponse;
import com.sixmen.backend.ai.notice.dto.NoticeAnalysisResultRequest;
import com.sixmen.backend.ai.notice.event.NoticeSavedEvent;
import com.sixmen.backend.ai.notice.repository.NoticeAnalysisRepository;
import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import java.time.Instant;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NoticeAnalysisService {

    private static final String NOT_FOUND_MESSAGE = "공지 분석 이력을 찾을 수 없습니다.";
    private static final Pattern HEADING_PATTERN = Pattern.compile("^#{1,4}\\s+(.+)$");
    // Why: 유니코드 이모지 주요 블록(이모티콘·픽토그램·딩벳·별 기호·국기용 지역표시문자) +
    // variation selector(FE0F)·ZWJ(200D). 완벽한 이모지 탐지는 아니지만 title에서 흔히
    // 쓰이는 이모지는 대부분 커버한다.
    private static final Pattern EMOJI_PATTERN = Pattern.compile(
            "[\\x{1F300}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{2B00}-\\x{2BFF}\\x{1F1E6}-\\x{1F1FF}\\x{FE0F}\\x{200D}]");
    // Why: Mattermost 커스텀 이모지·직접 타이핑한 표준 이모지는 유니코드 문자가 아니라
    // ":이름:" 콜론 표기 텍스트로 원문에 그대로 남는다(예: "공지입니다:heart:."). "14:00:00"
    // 같은 시간 표기와 헷갈리지 않도록, 콜론 사이가 숫자로만 이뤄진 구간은 이모지로 보지
    // 않는다(음수 lookahead) — 그 대가로 ":100:" 같은 순수 숫자 shortcode는 못 지운다.
    private static final Pattern SHORTCODE_EMOJI_PATTERN = Pattern.compile(":(?!\\d+:)[a-zA-Z0-9_+\\\\-]+:");
    // Why: 이모지 제거 후 자리에 U+00A0(non-breaking space)가 남을 수 있다 — Java의 \s와
    // String.trim()은 U+00A0을 공백으로 안 본다(의도적 설계). 흔히 섞여 들어오는 유사 공백
    // 문자만 추가로 보통 공백으로 정규화한다.
    private static final Pattern WHITESPACE_PATTERN = Pattern.compile("[\\s\\u00A0\\u2007\\u202F\\u3000]+");
    private static final int TITLE_MAX_LENGTH = 255;

    private final NoticeAnalysisRepository noticeAnalysisRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final WorkspaceRepository workspaceRepository;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * Mattermost 공지 수신 즉시 PENDING으로 저장하고, 커밋 이후 비동기 디스패치를 위한 이벤트를 발행한다.
     * {@code title}은 raw_text에서 즉시 파싱하지만 <b>SSE push 전용</b>이라 DB엔 저장하지 않는다 —
     * 히스토리 조회용 title은 GMS 분석 결과로만 채워진다.
     * {@code sourceUrl}은 호출부(MattermostOutgoingWebhookService)가 이미 조립해 넘긴 값을 그대로
     * 저장한다. title을 만들 수 없으면(멘션뿐인 메시지 등) 공지로 저장하지 않고 null을 반환한다 —
     * 이 경우 rawText 자체에 실질적 내용이 없어 SSE 알림·AI 분석 모두 의미가 없다.
     */
    @Transactional
    public Long receiveNotice(String channelId, String channelName, String rawText, Integer classNumber, String sourceUrl) {
        String title = parseTitle(rawText);
        if (title == null) {
            log.warn("공지 제목을 만들 수 없어 저장하지 않습니다(멘션만 있거나 본문이 비어 있음): channelId={}", channelId);
            return null;
        }
        NoticeAnalysis notice = NoticeAnalysis.create(
                channelId, channelName, rawText, classNumber, sourceUrl, Instant.now());
        Long id = noticeAnalysisRepository.save(notice).getId();
        eventPublisher.publishEvent(new NoticeSavedEvent(id, title, sourceUrl, classNumber));
        return id;
    }

    // Why: 공지는 관찰상 거의 항상 마크다운 헤딩(#/##/###/####)으로 시작한다. 헤딩이 아니면
    // 원문 첫 줄을 그대로 쓰되, 첫 줄이 "@멤버" 같은 멘션이면 그 다음 줄을 대신 쓴다 — 다음 줄이
    // 없으면(멘션만 있는 메시지) 공지가 아니라고 보고 저장 자체를 스킵한다(호출부에서 로그만
    // 남김). title에 이모지가 섞여 있으면 제거한다.
    private static String parseTitle(String rawText) {
        List<String> lines = rawText.lines().map(String::trim).filter(line -> !line.isBlank()).toList();
        if (lines.isEmpty()) {
            return null;
        }
        String candidate = lines.get(0);
        if (candidate.startsWith("@")) {
            if (lines.size() <= 1) {
                return null;
            }
            candidate = lines.get(1);
        }
        Matcher matcher = HEADING_PATTERN.matcher(candidate);
        String title = matcher.matches() ? matcher.group(1).trim() : candidate;
        title = SHORTCODE_EMOJI_PATTERN.matcher(title).replaceAll("");
        title = EMOJI_PATTERN.matcher(title).replaceAll("");
        title = WHITESPACE_PATTERN.matcher(title).replaceAll(" ").trim();
        if (title.isEmpty()) {
            return null;
        }
        return title.length() > TITLE_MAX_LENGTH ? title.substring(0, TITLE_MAX_LENGTH) : title;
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

    /** 전체공지 + 로그인 사용자가 속한 워크스페이스의 반 공지를 시간순으로 함께 반환한다(워크스페이스 미참여/반 미설정 시 전체공지만). */
    public List<NoticeAnalysisResponse> getForCurrentUser(Long userId) {
        return noticeAnalysisRepository
                .findByClassNumberIsNullOrClassNumberOrderByCreatedAtDesc(resolveWorkspaceClassNumber(userId)).stream()
                .map(NoticeAnalysisResponse::from)
                .toList();
    }

    // Why: 사용자는 실질적으로 워크스페이스 1개에만 속한다는 전제 하에, 첫 번째 소속
    // 워크스페이스의 classNumber를 신뢰 소스로 쓴다.
    private Integer resolveWorkspaceClassNumber(Long userId) {
        List<WorkspaceMember> memberships = workspaceMemberRepository.findAllByUserId(userId);
        if (memberships.isEmpty()) {
            return null;
        }
        return workspaceRepository.findById(memberships.getFirst().getWorkspaceId())
                .map(Workspace::getClassNumber)
                .orElse(null);
    }

    private NoticeAnalysis findById(Long id) {
        return noticeAnalysisRepository.findById(id)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, NOT_FOUND_MESSAGE));
    }
}
