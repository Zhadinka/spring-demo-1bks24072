package com.example.demo.auth;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.dto.TokenPairResponse;
import com.example.demo.dto.RegisterRequest;
import com.example.demo.exception.BadRequestException;
import com.example.demo.exception.RefreshRejectedException;
import com.example.demo.model.AccountStatus;
import com.example.demo.model.SessionStatus;
import com.example.demo.model.UserAccount;
import com.example.demo.model.UserSession;
import com.example.demo.repository.UserAccountRepository;
import com.example.demo.repository.UserSessionRepository;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class TokenSessionService {

    private final AuthService authService;
    private final JwtTokenProvider jwtTokenProvider;
    private final UserSessionRepository sessionRepository;
    private final UserAccountRepository accountRepository;
    private final Clock clock;

    @Transactional
    public TokenPairResponse login(String email, String password, String deviceId) {
        UserAccount account = authService.authenticate(email, password);
        return issuePair(account, normalizeDeviceId(deviceId));
    }

    @Transactional
    public TokenPairResponse register(RegisterRequest request) {
        if (request == null) {
            throw new BadRequestException("Registration body is required");
        }
        UserAccount account = authService.register(request.name(), request.email(), request.password());
        return issuePair(account, normalizeDeviceId(request.deviceId()));
    }

    /**
     * noRollbackFor нужен только для сценария replay: статус USED должен стать REVOKED,
     * даже если HTTP-операция завершается отказом. Любая техническая ошибка сохранения
     * новой пары остаётся обычным RuntimeException и откатывает всю транзакцию.
     */
    @Transactional(noRollbackFor = RefreshRejectedException.class)
    public TokenPairResponse refresh(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new BadRequestException("Field 'refreshToken' must not be blank");
        }

        final Claims claims;
        try {
            claims = jwtTokenProvider.validateRefreshToken(refreshToken);
        } catch (JwtException | IllegalArgumentException exception) {
            throw new RefreshRejectedException();
        }

        UserSession oldSession = sessionRepository.findByRefreshTokenForUpdate(refreshToken)
                .orElseThrow(RefreshRejectedException::new);
        Instant now = clock.instant();

        // Повторное предъявление ещё не истёкшего USED refresh обнаруживается как replay.
        // Сохраняем REVOKED в текущей транзакции, несмотря на последующий HTTP 401.
        if (oldSession.getStatus() == SessionStatus.USED) {
            if (oldSession.getRefreshTokenExpiry().isAfter(now)) {
                oldSession.setStatus(SessionStatus.REVOKED);
                sessionRepository.saveAndFlush(oldSession);
            }
            throw new RefreshRejectedException();
        }
        if (oldSession.getStatus() != SessionStatus.ACTIVE
                || !oldSession.getRefreshTokenExpiry().isAfter(now)
                || !claims.getSubject().equals(oldSession.getUsername())
                || !claims.getExpiration().toInstant().equals(oldSession.getRefreshTokenExpiry())) {
            throw new RefreshRejectedException();
        }

        UserAccount account = accountRepository.findByEmailIgnoreCase(oldSession.getUsername())
                .filter(value -> value.getStatus() == AccountStatus.ACTIVE)
                .orElseThrow(RefreshRejectedException::new);

        oldSession.setStatus(SessionStatus.USED);
        sessionRepository.save(oldSession);

        // Сохранение новой пары выполняется в той же транзакции. При ошибке БД
        // обновление старой записи до USED также будет отменено.
        return issuePair(account, oldSession.getDeviceId());
    }

    private TokenPairResponse issuePair(UserAccount account, String deviceId) {
        JwtTokenProvider.GeneratedToken access = jwtTokenProvider.createAccessToken(account);
        JwtTokenProvider.GeneratedToken refresh = jwtTokenProvider.createRefreshToken(account);

        UserSession session = new UserSession();
        session.setUsername(account.getEmail());
        session.setDeviceId(deviceId);
        session.setAccessToken(access.value());
        session.setRefreshToken(refresh.value());
        session.setAccessTokenExpiry(access.expiresAt());
        session.setRefreshTokenExpiry(refresh.expiresAt());
        session.setStatus(SessionStatus.ACTIVE);
        sessionRepository.saveAndFlush(session);

        return new TokenPairResponse(access.value(), refresh.value());
    }

    private static String normalizeDeviceId(String deviceId) {
        if (deviceId == null || deviceId.isBlank()) {
            return null;
        }
        return deviceId.trim();
    }
}
