package com.example.demo.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.auth.TokenSessionService;
import com.example.demo.dto.AccountResponse;
import com.example.demo.dto.LoginRequest;
import com.example.demo.dto.RefreshRequest;
import com.example.demo.dto.RegisterRequest;
import com.example.demo.dto.TokenPairResponse;
import com.example.demo.exception.BadRequestException;
import com.example.demo.security.LabUserPrincipal;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
public class AuthController {

    private final TokenSessionService tokenSessionService;

    @PostMapping("/auth/login")
    public TokenPairResponse login(@RequestBody LoginRequest request) {
        if (request == null) {
            throw new BadRequestException("Login body is required");
        }
        return tokenSessionService.login(request.email(), request.password(), request.deviceId());
    }

    @PostMapping("/auth/register")
    public ResponseEntity<TokenPairResponse> register(@RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(tokenSessionService.register(request));
    }

    @PostMapping("/auth/refresh")
    public TokenPairResponse refresh(@RequestBody RefreshRequest request) {
        if (request == null) {
            throw new BadRequestException("Refresh body is required");
        }
        return tokenSessionService.refresh(request.refreshToken());
    }

    // Сохраняем прежний endpoint профиля приложения, но теперь он защищён Bearer access JWT.
    @GetMapping("/api/auth/me")
    @PreAuthorize("isAuthenticated()")
    public AccountResponse me(@AuthenticationPrincipal LabUserPrincipal principal) {
        return new AccountResponse(principal.getAccountId(), principal.getUsername(), principal.getRole(),
                principal.getStatus(), principal.getCustomerId());
    }
}
