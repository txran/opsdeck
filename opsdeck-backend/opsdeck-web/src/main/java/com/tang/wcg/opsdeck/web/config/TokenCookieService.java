package com.tang.wcg.opsdeck.web.config;

import com.tang.wcg.opsdeck.system.auth.TokenService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 长短令牌 Cookie 读写。两枚令牌都是 HttpOnly，由 Redis 控制有效期（访问即续期）。
 */
@Component
@RequiredArgsConstructor
public class TokenCookieService {

    public static final String LONG_COOKIE = "OPSDECK_LONG_TOKEN";
    public static final String SHORT_COOKIE = "OPSDECK_SHORT_TOKEN";

    private final TokenService tokenService;

    public String read(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    public String readLong(HttpServletRequest request) {
        return read(request, LONG_COOKIE);
    }

    public String readShort(HttpServletRequest request) {
        return read(request, SHORT_COOKIE);
    }

    public void writeLong(HttpServletResponse response, String token) {
        write(response, LONG_COOKIE, token, tokenService.longTtl());
    }

    public void writeShort(HttpServletResponse response, String token) {
        write(response, SHORT_COOKIE, token, tokenService.shortTtl());
    }

    public void clearAll(HttpServletResponse response) {
        write(response, LONG_COOKIE, "", Duration.ZERO);
        write(response, SHORT_COOKIE, "", Duration.ZERO);
    }

    private void write(HttpServletResponse response, String name, String value, Duration maxAge) {
        ResponseCookie cookie = ResponseCookie.from(name, value)
                .httpOnly(true)
                .path("/")
                .sameSite("Lax")
                .maxAge(maxAge)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}
