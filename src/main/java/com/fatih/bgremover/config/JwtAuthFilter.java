package com.fatih.bgremover.config;

import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import com.fatih.bgremover.service.UserService;

@Component
public class JwtAuthFilter extends OncePerRequestFilter {
    private static final String ACCESS_COOKIE_NAME = "backdroply_access";
    private static final String LEGACY_ACCESS_COOKIE_NAME = "clipcut_access";

    private final JwtService jwtService;
    private final UserService userService;

    public JwtAuthFilter(JwtService jwtService, UserService userService) {
        this.jwtService = jwtService;
        this.userService = userService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
        throws ServletException, IOException {
        String auth = request.getHeader(HttpHeaders.AUTHORIZATION);
        String token = null;
        if (auth != null && auth.startsWith("Bearer ")) {
            token = auth.substring(7);
        } else {
            token = cookieToken(request.getCookies(), ACCESS_COOKIE_NAME);
            if (token == null || token.isBlank()) {
                token = cookieToken(request.getCookies(), LEGACY_ACCESS_COOKIE_NAME);
            }
        }
        if (token != null && !token.isBlank()) {
            authenticateFromToken(request, token);
        }
        filterChain.doFilter(request, response);
    }

    private void authenticateFromToken(HttpServletRequest request, String token) {
        try {
            Claims claims = jwtService.parse(token);
            Long userId = Long.parseLong(claims.getSubject());
            String email = String.valueOf(claims.get("email"));
            String name = String.valueOf(claims.get("name"));
            int tokenVersion = resolveTokenVersion(claims);
            if (!userService.tokenVersionMatches(userId, tokenVersion)) {
                SecurityContextHolder.clearContext();
                return;
            }
            CurrentUser currentUser = new CurrentUser(userId, email, name, tokenVersion);
            UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(currentUser, null, List.of());
            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authentication);
        } catch (Exception ignored) {
            SecurityContextHolder.clearContext();
        }
    }

    private int resolveTokenVersion(Claims claims) {
        Object claim = claims.get("tv");
        if (claim instanceof Number number) {
            return number.intValue();
        }
        if (claim instanceof String str) {
            try {
                return Integer.parseInt(str);
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }
        return 0;
    }

    private String cookieToken(Cookie[] cookies, String name) {
        if (cookies == null || cookies.length == 0) {
            return null;
        }
        for (Cookie c : cookies) {
            if (name.equals(c.getName())) {
                return c.getValue();
            }
        }
        return null;
    }
}
