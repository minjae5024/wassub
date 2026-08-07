package com.sixmen.backend.user.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CurrentUserControllerTest {

    private static final String INSTANCE_ID = "lab.ssafy.com";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserToolAccountRepository accountRepository;

    @Autowired
    private JwtTokenProvider tokenProvider;

    private User user;
    private String accessToken;

    @BeforeEach
    void setUp() {
        user = userRepository.save(User.create("김기호", "current-user@example.com"));
        accessToken = tokenProvider.generateAccessToken(user);
    }

    @Test
    @DisplayName("로그인 사용자 조회_GitLab 계정 있음_GitLab 숫자 id와 프로필을 반환한다")
    void getCurrentUser_withGitLabAccount_returnsGitLabIdentity() throws Exception {
        accountRepository.save(UserToolAccount.create(
                user, ToolProvider.GITLAB, INSTANCE_ID, "30128",
                "11kkh19", "김기호", "current-user@example.com", "https://lab.ssafy.com/avatar.png"));

        mockMvc.perform(get("/api/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value(user.getId()))
                .andExpect(jsonPath("$.data.gitlabUserId").value(30128))
                .andExpect(jsonPath("$.data.gitlabUsername").value("11kkh19"))
                .andExpect(jsonPath("$.data.gitlabName").value("김기호"))
                .andExpect(jsonPath("$.data.gitlabInstanceId").value(INSTANCE_ID));
    }

    @Test
    @DisplayName("로그인 사용자 조회_GitLab 계정 없음_GitLab 필드는 null로 반환한다")
    void getCurrentUser_withoutGitLabAccount_returnsNullGitLabFields() throws Exception {
        mockMvc.perform(get("/api/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value(user.getId()))
                .andExpect(jsonPath("$.data.gitlabUserId").doesNotExist())
                .andExpect(jsonPath("$.data.gitlabUsername").doesNotExist());
    }

    @Test
    @DisplayName("로그인 사용자 조회_토큰 없음_401을 반환한다")
    void getCurrentUser_withoutToken_returnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized());
    }
}
