package com.example.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.example.demo.auth.AuthService;
import com.example.demo.auth.TokenSessionService;
import com.example.demo.dto.TokenPairResponse;
import com.example.demo.exception.RefreshRejectedException;
import com.example.demo.model.SessionStatus;
import com.example.demo.model.UserSession;
import com.example.demo.repository.UserAccountRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.repository.UserSessionRepository;

@SpringBootTest
class TokenSessionServiceTests {

    @Autowired AuthService authService;
    @Autowired TokenSessionService tokenSessionService;
    @Autowired UserSessionRepository sessionRepository;
    @Autowired UserAccountRepository accountRepository;
    @Autowired UserRepository userRepository;

    @BeforeEach
    void cleanDatabase() {
        sessionRepository.deleteAll();
        accountRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void refreshRotatesPairAndReplayRevokesUsedSession() {
        authService.register("JWT Test", "jwt-test@example.com", "StrongPassword123!");

        TokenPairResponse firstPair = tokenSessionService.login(
                "jwt-test@example.com", "StrongPassword123!", "test-device");
        assertEquals(1, sessionRepository.count());

        TokenPairResponse secondPair = tokenSessionService.refresh(firstPair.refreshToken());
        assertNotEquals(firstPair.accessToken(), secondPair.accessToken());
        assertNotEquals(firstPair.refreshToken(), secondPair.refreshToken());

        List<UserSession> afterRotation = sessionRepository.findAll();
        assertEquals(2, afterRotation.size());
        assertEquals(1, afterRotation.stream().filter(s -> s.getStatus() == SessionStatus.USED).count());
        assertEquals(1, afterRotation.stream().filter(s -> s.getStatus() == SessionStatus.ACTIVE).count());

        assertThrows(RefreshRejectedException.class,
                () -> tokenSessionService.refresh(firstPair.refreshToken()));

        List<UserSession> afterReplay = sessionRepository.findAll();
        assertEquals(2, afterReplay.size());
        assertEquals(1, afterReplay.stream().filter(s -> s.getStatus() == SessionStatus.REVOKED).count());
        assertEquals(1, afterReplay.stream().filter(s -> s.getStatus() == SessionStatus.ACTIVE).count());
    }
}
