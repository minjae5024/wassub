package com.sixmen.backend.integration.gitlab;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.hamcrest.Matchers.instanceOf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;

import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.gitlab.handler.GitLabOAuthSuccessHandler;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class GitLabOAuthControllerTest {
    @Autowired MockMvc mockMvc;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JwtTokenProvider tokenProvider;
    private String accessToken;
    private Long userId;

    @BeforeEach
    void setUp() {
        User user = users.save(User.of("OAuth User", "oauth@example.com", passwordEncoder.encode("pw"), "USER"));
        userId = user.getId();
        accessToken = tokenProvider.generateAccessToken(user);
    }

    @Test
    void connect_requires_service_jwt() throws Exception {
        mockMvc.perform(get("/api/integrations/gitlab/connect"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void connect_redirects_to_oauth_and_bridges_user_in_session() throws Exception {
        mockMvc.perform(get("/api/integrations/gitlab/connect")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/oauth2/authorization/gitlab"))
                .andExpect(request().sessionAttribute(GitLabOAuthSuccessHandler.SESSION_USER_ID, userId))
                .andExpect(request().sessionAttribute(GitLabOAuthSuccessHandler.SESSION_STARTED_AT,
                        instanceOf(Instant.class)));
    }
}
