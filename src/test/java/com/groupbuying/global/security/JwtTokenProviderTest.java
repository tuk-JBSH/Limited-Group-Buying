package com.groupbuying.global.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 스프링 없이 JwtTokenProvider만 직접 생성해서 검증하는 단위 테스트
class JwtTokenProviderTest {

    private static final String SECRET = "test_secret_key_minimum_32_bytes_long_for_hs256";
    private static final String OTHER_SECRET = "other_secret_key_minimum_32_bytes_long_for_hs256";

    private JwtTokenProvider jwtTokenProvider;

    @BeforeEach
    void setUp() {
        jwtTokenProvider = new JwtTokenProvider(new JwtProperties(SECRET, 3600));
    }

    @Test
    @DisplayName("생성한 토큰은 유효하고, 담은 uid를 그대로 꺼낼 수 있다")
    void createToken_isValidAndKeepsUid() {
        // given
        Long uid = 42L;

        // when
        String token = jwtTokenProvider.createToken(uid);

        // then
        assertThat(jwtTokenProvider.validateToken(token)).isTrue();
        assertThat(jwtTokenProvider.getUid(token)).isEqualTo(uid);
    }

    @Test
    @DisplayName("다른 비밀키로 서명한 토큰은 유효하지 않다")
    void validateToken_signedWithOtherKey_returnsFalse() {
        // given: 같은 uid지만 다른 키로 서명한 토큰
        SecretKey otherKey = Keys.hmacShaKeyFor(OTHER_SECRET.getBytes(StandardCharsets.UTF_8));
        String forged = Jwts.builder().subject("42")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3_600_000))
                .signWith(otherKey).compact();

        // when & then
        assertThat(jwtTokenProvider.validateToken(forged)).isFalse();
    }

    @Test
    @DisplayName("만료된 토큰은 유효하지 않다")
    void validateToken_expired_returnsFalse() {
        // given: 만료 시간을 음수로 줘서 발급 즉시 만료된 토큰을 만든다
        JwtTokenProvider expiredProvider = new JwtTokenProvider(new JwtProperties(SECRET, -10));
        String expired = expiredProvider.createToken(42L);

        // when & then
        assertThat(jwtTokenProvider.validateToken(expired)).isFalse();
    }

    @Test
    @DisplayName("내용을 바꾼 토큰은 유효하지 않다 (서명 불일치)")
    void validateToken_tampered_returnsFalse() {
        // given: 정상 토큰의 서명 부분 "첫" 글자를 바꿈
        // (마지막 글자는 base64 패딩 비트 때문에 바꿔도 같은 서명으로 해석될 수 있어 실행마다 결과가 달라진다)
        String token = jwtTokenProvider.createToken(42L);
        int signatureStart = token.lastIndexOf('.') + 1;
        char first = token.charAt(signatureStart);
        String tampered = token.substring(0, signatureStart) + (first == 'A' ? 'B' : 'A')
                + token.substring(signatureStart + 1);

        // when & then
        assertThat(jwtTokenProvider.validateToken(tampered)).isFalse();
    }

    @Test
    @DisplayName("JWT 형식이 아닌 문자열은 유효하지 않다")
    void validateToken_malformed_returnsFalse() {
        assertThat(jwtTokenProvider.validateToken("not-a-jwt")).isFalse();
        assertThat(jwtTokenProvider.validateToken("")).isFalse();
    }

    @Test
    @DisplayName("유효하지 않은 토큰에서 uid를 꺼내면 예외가 발생한다")
    void getUid_invalidToken_throwsException() {
        assertThatThrownBy(() -> jwtTokenProvider.getUid("not-a-jwt"))
                .isInstanceOf(io.jsonwebtoken.JwtException.class);
    }
}
