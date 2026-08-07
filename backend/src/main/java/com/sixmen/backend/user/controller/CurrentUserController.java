package com.sixmen.backend.user.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.mattermost.pairing.MattermostPairingService;
import com.sixmen.backend.user.controller.api.CurrentUserApi;
import com.sixmen.backend.user.dto.CurrentUserResponse;
import com.sixmen.backend.user.dto.MattermostLinkCodeResponse;
import com.sixmen.backend.user.service.CurrentUserService;
import com.sixmen.backend.user.service.UserWithdrawalService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/me")
public class CurrentUserController implements CurrentUserApi {

    private final CurrentUserService service;
    private final MattermostPairingService mattermostPairingService;
    private final UserWithdrawalService withdrawalService;

    @Override
    @GetMapping
    public ApiResponse<CurrentUserResponse> getCurrentUser(@AuthenticationPrincipal Long userId) {
        return ApiResponse.success(service.getCurrentUser(userId));
    }

    @Override
    @PostMapping("/mattermost-link-code")
    public ApiResponse<MattermostLinkCodeResponse> issueMattermostLinkCode(@AuthenticationPrincipal Long userId) {
        return ApiResponse.success(new MattermostLinkCodeResponse(mattermostPairingService.regenerateLinkCode(userId)));
    }

    @Override
    @DeleteMapping
    public ApiResponse<Void> withdraw(@AuthenticationPrincipal Long userId) {
        withdrawalService.withdraw(userId);
        return ApiResponse.empty();
    }
}
