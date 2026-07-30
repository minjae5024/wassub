package com.sixmen.backend.user.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.user.controller.api.CurrentUserApi;
import com.sixmen.backend.user.dto.CurrentUserResponse;
import com.sixmen.backend.user.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/me")
public class CurrentUserController implements CurrentUserApi {

    private final CurrentUserService service;

    @Override
    @GetMapping
    public ApiResponse<CurrentUserResponse> getCurrentUser(@AuthenticationPrincipal Long userId) {
        return ApiResponse.success(service.getCurrentUser(userId));
    }
}
