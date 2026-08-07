package com.sixmen.backend.auth.controller;

import com.sixmen.backend.auth.dto.OAuthCodeExchangeRequest;
import com.sixmen.backend.auth.dto.TokenResponse;
import com.sixmen.backend.auth.service.AuthService;
import com.sixmen.backend.auth.service.OAuthLoginCodeService;
import com.sixmen.backend.global.exception.InvalidTokenException;
import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth/oauth")
@RequiredArgsConstructor
public class OAuthExchangeController implements OAuthExchangeApi {

    private final OAuthLoginCodeService loginCodeService;
    private final UserRepository userRepository;
    private final AuthService authService;

    @Override
    @PostMapping("/exchange")
    public ApiResponse<TokenResponse> exchange(@Valid @RequestBody OAuthCodeExchangeRequest request) {
        Long userId = loginCodeService.consume(request.code());
        User user = userRepository.findById(userId).orElseThrow(InvalidTokenException::new);
        return ApiResponse.success(authService.issueTokens(user));
    }
}
