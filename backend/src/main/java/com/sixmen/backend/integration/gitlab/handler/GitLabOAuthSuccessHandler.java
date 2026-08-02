package com.sixmen.backend.integration.gitlab.handler;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient;
import com.sixmen.backend.integration.gitlab.exception.GitLabIntegrationException;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.auth.service.OAuthLoginCodeService;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.toolaccount.service.GitLabUserAccountService;
import com.sixmen.backend.integration.gitlab.service.GitLabSetupAuthorizationService;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import java.security.SecureRandom;
import java.util.Base64;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

@Component
@Slf4j
public class GitLabOAuthSuccessHandler implements AuthenticationSuccessHandler {
    public static final String SESSION_USER_ID = "gitlab.oauth.user-id";
    public static final String SESSION_STARTED_AT = "gitlab.oauth.started-at";
    public static final String SESSION_PURPOSE = "gitlab.oauth.purpose";
    public static final String PURPOSE_LOGIN = "LOGIN";
    /** 이미 로그인한 사용자가 워크스페이스를 추가로 만들기 위해 setupTicket 만 재발급받는 흐름. */
    public static final String PURPOSE_WORKSPACE_SETUP = "WORKSPACE_SETUP";
    private final OAuth2AuthorizedClientService authorizedClientService;
    private final GitLabApiClient apiClient;
    private final OAuthTokenCipher cipher;
    private final GitLabOAuthFailureHandler failureHandler;
    private final GitLabUserAccountService accountService;
    private final OAuthLoginCodeService loginCodeService;
    private final GitLabSetupAuthorizationService setupAuthorizationService;
    private final WorkspaceMemberRepository memberRepository;
    private final String frontendBaseUrl;

    public GitLabOAuthSuccessHandler(OAuth2AuthorizedClientService authorizedClientService, GitLabApiClient apiClient,
                                     OAuthTokenCipher cipher, GitLabOAuthFailureHandler failureHandler,
                                     GitLabUserAccountService accountService, OAuthLoginCodeService loginCodeService,
                                     GitLabSetupAuthorizationService setupAuthorizationService,
                                     WorkspaceMemberRepository memberRepository,
                                     @Value("${app.frontend-base-url}") String frontendBaseUrl) {
        this.authorizedClientService = authorizedClientService; this.apiClient = apiClient;
        this.cipher = cipher; this.failureHandler = failureHandler;
        this.accountService = accountService; this.loginCodeService = loginCodeService;
        this.setupAuthorizationService = setupAuthorizationService; this.memberRepository = memberRepository;
        this.frontendBaseUrl = frontendBaseUrl;
    }

    // Why: DB 쓰기는 GitLabUserAccountWriter가 REQUIRES_NEW로 직접 관리한다.
    // 이 메서드에 @Transactional을 걸면 예외를 잡고 rethrow하지 않는 아래 catch가 커밋으로 이어진다.
    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        HttpSession session = request.getSession(false);
        String purpose = session == null ? null : (String) session.getAttribute(SESSION_PURPOSE);
        try {
            if (PURPOSE_LOGIN.equals(purpose)) {
                handleLogin(response, authentication, session);
            } else if (PURPOSE_WORKSPACE_SETUP.equals(purpose)) {
                handleWorkspaceSetup(response, authentication, session);
            } else {
                rejectUnsupportedPurpose(authentication, session, purpose);
            }
        } catch (RuntimeException e) {
            log.warn("GitLab OAuth failed: purpose={}", purpose, e);
            failureHandler.onAuthenticationFailure(request, response,
                    new AuthenticationServiceException("GitLab OAuth failed", e));
        }
    }

    private void handleLogin(HttpServletResponse response, Authentication authentication,
                             HttpSession session) throws IOException {
        if (!(authentication instanceof OAuth2AuthenticationToken oauth)) throw new GitLabIntegrationException("Invalid OAuth authentication");
        try {
            OAuth2AuthorizedClient client = authorizedClientService.loadAuthorizedClient(
                    oauth.getAuthorizedClientRegistrationId(), oauth.getName());
            if (client == null || client.getAccessToken() == null) {
                throw new GitLabIntegrationException("OAuth token response is incomplete");
            }
            GitLabApiClient.GitLabUser gitLabUser = apiClient.findCurrentUser(client.getAccessToken().getTokenValue());
            User user = accountService.findOrCreate(gitLabUser);
            String code = loginCodeService.issue(user.getId());
            UriComponentsBuilder redirect = UriComponentsBuilder.fromUriString(frontendBaseUrl)
                    .path("/auth/callback").queryParam("code", code);
            // Why: 워크스페이스가 없는 사용자는 로그인 직후 온보딩에서 GitLab 프로젝트 목록을 조회해야 한다.
            // 여기서 토큰을 버리면 같은 scope의 토큰을 얻으려 OAuth를 한 번 더 타야 하므로, 이 경우에만
            // 5분 TTL로 보관한다. ADR-0005가 금지하는 것은 DB 영속화이며 짧은 Redis 보관은 그 대상이 아니다.
            if (memberRepository.findAllByUserId(user.getId()).isEmpty()) {
                String ticket = generateTicket();
                setupAuthorizationService.store(ticket, user.getId(),
                        cipher.encrypt(client.getAccessToken().getTokenValue()));
                redirect.queryParam("setupTicket", ticket);
            }
            response.sendRedirect(redirect.toUriString());
        } finally {
            authorizedClientService.removeAuthorizedClient(oauth.getAuthorizedClientRegistrationId(), oauth.getName());
            clear(session);
        }
    }

    /**
     * 이미 로그인한 사용자가 워크스페이스를 추가하려는 흐름. 로그인 code 는 발급하지 않고
     * setupTicket 만 재발급한다.
     *
     * <p>Why: 로그인 핸들러는 멤버십이 없을 때만 티켓을 발급하므로 워크스페이스를 이미 가진
     * 사용자는 두 번째 워크스페이스를 만들 수 없다. 이 경로는 멤버십 수와 무관하게 발급한다.
     */
    private void handleWorkspaceSetup(HttpServletResponse response, Authentication authentication,
                                      HttpSession session) throws IOException {
        if (!(authentication instanceof OAuth2AuthenticationToken oauth)) throw new GitLabIntegrationException("Invalid OAuth authentication");
        try {
            OAuth2AuthorizedClient client = authorizedClientService.loadAuthorizedClient(
                    oauth.getAuthorizedClientRegistrationId(), oauth.getName());
            if (client == null || client.getAccessToken() == null) {
                throw new GitLabIntegrationException("OAuth token response is incomplete");
            }
            GitLabApiClient.GitLabUser gitLabUser = apiClient.findCurrentUser(client.getAccessToken().getTokenValue());
            User user = accountService.findOrCreate(gitLabUser);
            // Why: 콜백은 시작 요청과 다른 인증 문맥으로 돌아온다. 시작한 사용자와 GitLab 으로 인증한
            // 사용자가 다르면 남의 계정에 워크스페이스를 연결할 수 있으므로 거부한다.
            Object startedBy = session == null ? null : session.getAttribute(SESSION_USER_ID);
            if (!user.getId().equals(startedBy)) {
                throw new GitLabIntegrationException("GitLab account does not match the requesting user");
            }
            String ticket = generateTicket();
            setupAuthorizationService.store(ticket, user.getId(),
                    cipher.encrypt(client.getAccessToken().getTokenValue()));
            String redirect = UriComponentsBuilder.fromUriString(frontendBaseUrl)
                    .path("/workspaces/new").queryParam("setupTicket", ticket)
                    .toUriString();
            response.sendRedirect(redirect);
        } finally {
            authorizedClientService.removeAuthorizedClient(oauth.getAuthorizedClientRegistrationId(), oauth.getName());
            clear(session);
        }
    }

    // Why: 세션이 유실되면 purpose도 함께 사라진다. 알 수 없는 목적을 특정 흐름으로 추측해 처리하지 않고 거부한다.
    private void rejectUnsupportedPurpose(Authentication authentication, HttpSession session, String purpose) {
        if (authentication instanceof OAuth2AuthenticationToken oauth) {
            authorizedClientService.removeAuthorizedClient(oauth.getAuthorizedClientRegistrationId(), oauth.getName());
        }
        clear(session);
        throw new GitLabIntegrationException("Unsupported GitLab OAuth purpose: " + purpose);
    }

    private String generateTicket() {
        byte[] randomBytes = new byte[32];
        new SecureRandom().nextBytes(randomBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }

    private void clear(HttpSession session) {
        if (session == null) return;
        session.removeAttribute(SESSION_USER_ID);
        session.removeAttribute(SESSION_STARTED_AT);
        session.removeAttribute(SESSION_PURPOSE);
    }
}
