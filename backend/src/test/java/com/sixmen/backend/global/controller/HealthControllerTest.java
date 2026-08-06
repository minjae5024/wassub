package com.sixmen.backend.global.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class HealthControllerTest {

    private static final String PATH = "/api/health";

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("인증 없이 200 UP을 응답한다")
    void respondsWithoutAuthentication() throws Exception {
        // 매핑 경로와 PUBLIC_PATHS 등록이 함께 맞아야 통과한다. 에이전트의 기본
        // 헬스체크 대상이라 인증이 걸리면 설치된 모든 에이전트가 401을 관측하고,
        // 그것을 "서비스 장애"로 보고한다.
        mockMvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    @DisplayName("경로가 /api 아래에 있다 — nginx가 /api만 백엔드로 프록시한다")
    void isServedUnderApiPrefix() throws Exception {
        // /health로 되돌아가면 nginx에서 프론트로 라우팅돼 백엔드가 죽어도 200이
        // 돌아온다. 그 회귀를 여기서 막는다.
        mockMvc.perform(get("/health")).andExpect(status().isUnauthorized());
    }
}
