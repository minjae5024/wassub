package com.sixmen.backend.mattermost.slashcommand;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.mattermost.slashcommand.dto.MattermostSlashCommandRequest;
import com.sixmen.backend.mattermost.slashcommand.dto.MattermostSlashCommandResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(MattermostSlashCommandController.class)
@AutoConfigureMockMvc(addFilters = false)
class MattermostSlashCommandControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MattermostSlashCommandService slashCommandService;

    @Test
    void handleCommand_validToken_returnsOk_withResponseBody() throws Exception {
        when(slashCommandService.isValidToken("correct-token")).thenReturn(true);
        when(slashCommandService.handleCommand(any())).thenReturn(
                new MattermostSlashCommandResponse("ephemeral", "저장된 메시지가 없습니다."));

        mockMvc.perform(post("/api/mattermost/slash-command")
                        .param("token", "correct-token")
                        .param("channel_id", "channel-1")
                        .param("user_id", "user-1")
                        .param("user_name", "hjw")
                        .param("command", "/wassub"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"response_type": "ephemeral", "text": "저장된 메시지가 없습니다."}
                        """));

        verify(slashCommandService).handleCommand(new MattermostSlashCommandRequest(
                "correct-token", null, null, "channel-1", null, "user-1", "hjw", "/wassub", null
        ));
    }

    @Test
    void handleCommand_invalidToken_returnsUnauthorized_andDoesNotDelegate() throws Exception {
        when(slashCommandService.isValidToken("wrong-token")).thenReturn(false);

        mockMvc.perform(post("/api/mattermost/slash-command")
                        .param("token", "wrong-token"))
                .andExpect(status().isUnauthorized());

        verify(slashCommandService, never()).handleCommand(any());
    }

    @Test
    void handleCommand_missingToken_returnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/mattermost/slash-command"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(slashCommandService);
    }
}
