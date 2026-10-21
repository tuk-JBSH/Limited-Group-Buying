package com.groupbuying.global.security;

import com.groupbuying.domain.user.Role;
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
    public String createToken(Long uid, Role role) {
        Date start = new Date();
        Date end =  new Date(start.getTime() + expirationTime * MILLIS_PER_SECOND);

        return Jwts.builder().subject(String.valueOf(uid)).claim("role", role.name())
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
            Claims claims = getPayload(token);
            String roleName = claims.get("role",  String.class);
            if(roleName != null) {
                Role.valueOf(roleName);
                if (roleName.equals(Role.USER.name()) || roleName.equals(Role.SELLER.name())) {
                    return true;
                }
            }
        }
        catch (JwtException | IllegalArgumentException e){
            log.warn("에러: {}", e.getMessage());
            return false;
        }
        return false;
    }

    public Long getUid(String token) {
        // JwtException -> 토큰 만료 또는 손상된 토큰에 대한 예외 클래스
        String uid = getPayload(token).getSubject();
        return Long.valueOf(uid);
    }

    public Role getRole(String token) {
        String role = getPayload(token).get("role", String.class);
        return  Role.valueOf(role);
    }
}