package com.eduhub.identity.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.eduhub.identity.application.exception.IdentityAuthenticationException;
import com.eduhub.identity.domain.enums.AccessTokenPurpose;
import com.eduhub.identity.domain.model.Role;
import com.eduhub.identity.domain.model.User;
import com.eduhub.shared.exception.ErrorCode;
import java.time.Instant;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

class TokenServiceTest {
    private final JwtEncoder jwtEncoder = mock(JwtEncoder.class);
    private final TokenService service = new TokenService(jwtEncoder);

    @Test
    void temporaryPasswordsAreFreshUrlSafeSecretsWithinBcryptByteLimit() {
        String firstPassword = service.generateTemporaryPassword();
        String secondPassword = service.generateTemporaryPassword();
        assertThat(firstPassword).matches("[A-Za-z0-9_-]{43}");
        assertThat(secondPassword).isNotEqualTo(firstPassword);
        assertThat(firstPassword.getBytes(java.nio.charset.StandardCharsets.UTF_8).length)
                .isLessThanOrEqualTo(72);
        verifyNoInteractions(jwtEncoder);
    }

    @Test
    void readsAuthenticatedPrincipalWithoutDecodingTokenAgain() {
        Jwt authenticatedJwt = Jwt.withTokenValue("unit-token")
                .header("alg", "HS256")
                .subject("account")
                .claim("uid", 7L)
                .claim("sid", 9L)
                .build();
        assertThat(service.requireAuthenticatedClaims(authenticatedJwt))
                .isEqualTo(new TokenService.TokenClaims(7L, 9L, "account"));
        verifyNoInteractions(jwtEncoder);
    }

    @Test
    void rejectsMissingPrincipalAtServiceBoundary() {
        assertThatThrownBy(() -> service.requireAuthenticatedClaims(null))
                .isInstanceOfSatisfying(
                        IdentityAuthenticationException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.UNAUTHENTICATED));
        verifyNoInteractions(jwtEncoder);
    }

    @Test
    void malformedPrincipalFailsWithAuthenticationErrorInsteadOfNullPointerException() {
        Jwt missingSessionId = Jwt.withTokenValue("unit-token")
                .header("alg", "HS256")
                .subject("account")
                .claim("uid", 7L)
                .build();
        assertThatThrownBy(() -> service.requireAuthenticatedClaims(missingSessionId))
                .isInstanceOfSatisfying(
                        IdentityAuthenticationException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.UNAUTHENTICATED));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void issuesRestrictedPurposeWithoutBusinessAuthoritiesForFirstLogin(boolean firstLogin) {
        User account = new User();
        account.setId(7L);
        account.setUsername("student");
        account.setFirstLogin(firstLogin);
        Role role = new Role();
        role.setRoleName("STUDENT");
        account.setRole(role);
        when(jwtEncoder.encode(any()))
                .thenReturn(Jwt.withTokenValue("signed-token")
                        .header("alg", "HS256")
                        .subject("student")
                        .build());
        Instant issuedAt = Instant.parse("2026-11-18T17:30:00Z");
        assertThat(service.generateAccessToken(account, 9L, issuedAt, issuedAt.plusSeconds(900)))
                .isEqualTo("signed-token");
        var parameters = ArgumentCaptor.forClass(JwtEncoderParameters.class);
        verify(jwtEncoder).encode(parameters.capture());
        var claims = parameters.getValue().getClaims();
        assertThat(claims.getClaimAsString(AccessTokenPurpose.CLAIM_NAME))
                .isEqualTo(firstLogin ? "PASSWORD_CHANGE" : "ACCESS");
        assertThat(claims.getClaims()).containsEntry("uid", 7L).containsEntry("sid", 9L);
        assertThat(claims.getSubject()).isEqualTo("student");
        if (firstLogin) assertThat(claims.getClaims()).doesNotContainKey("role");
        else assertThat(claims.getClaimAsString("role")).isEqualTo("STUDENT");
        assertThat(Objects.requireNonNull(parameters.getValue().getJwsHeader())
                        .getAlgorithm()
                        .getName())
                .isEqualTo("HS256");
    }
}
