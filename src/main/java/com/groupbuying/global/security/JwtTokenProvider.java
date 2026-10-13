package com.groupbuying.global.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;


@Component
public class JwtTokenProvider {
    private static final Logger log = LoggerFactory.getLogger(JwtTokenProvider.class);
    private final long expirationTime;
    private final SecretKey key;
    private final static int MILLIS_PER_SECOND = 1000;

    public JwtTokenProvider(JwtProperties jwtProperties) {
        String secret = jwtProperties.secret();
        this.expirationTime = jwtProperties.expirationTime();
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    // 헤더, 내용, 서명
    public String createToken(Long uid) {
        Date start = new Date();
        Date end =  new Date(start.getTime() + expirationTime * MILLIS_PER_SECOND);
        return Jwts.builder().subject(String.valueOf(uid))
                .issuedAt(start).expiration(end).signWith(key).compact();
    }

    private Claims getPayload(String token) {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    }

    public boolean validateToken(String token) {
        try{
            if(token == null || token.isEmpty()){
                return false;
            }
            // JwtException -> 토큰 만료 또는 손상된 토큰에 대한 예외 클래스
            getPayload(token);
        }
        catch (JwtException | IllegalArgumentException e){
            log.warn("에러: {}", e.getMessage());
            return false;
        }
        return true;
    }

    public Long getUid(String token) {
        // JwtException -> 토큰 만료 또는 손상된 토큰에 대한 예외 클래스
        validateToken(token);
        String uid = getPayload(token).getSubject();
        return Long.valueOf(uid);
    }
}