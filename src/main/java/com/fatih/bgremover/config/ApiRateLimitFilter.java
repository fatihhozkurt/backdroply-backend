package com.fatih.bgremover.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.Iterator;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class ApiRateLimitFilter extends OncePerRequestFilter {
    private static final String RATE_LIMIT_ERROR = "{\"error\":\"Rate limit exceeded. Slow down and retry.\"}";
    private static final int MAX_COUNTER_SIZE = 10_000;

    private record Counter(long minuteEpoch, AtomicInteger count) {}

    private final AppProperties appProperties;
    private final ConcurrentMap<String, Counter> counters = new ConcurrentHashMap<>();

    public ApiRateLimitFilter(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
        throws ServletException, IOException {
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = request.getRequestURI();
        int limit = resolveLimit(path);
        if (limit <= 0) {
            filterChain.doFilter(request, response);
            return;
        }

        String key = bucket(path) + ":" + identityKey(request);
        if (!consume(key, limit)) {
            response.setStatus(429);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write(RATE_LIMIT_ERROR);
            return;
        }

        filterChain.doFilter(request, response);
    }

    private int resolveLimit(String path) {
        if (path == null || path.isBlank()) {
            return 0;
        }
        if (path.equals("/api/v1/billing/webhook")) {
            return appProperties.getRateLimit().getWebhookPerMinute();
        }
        if (path.equals("/api/v1/media/video/frame")) {
            return appProperties.getRateLimit().getFrameExtractPerMinute();
        }
        if (path.equals("/api/v1/media/image") || path.equals("/api/v1/media/video")) {
            return appProperties.getRateLimit().getProcessPerMinute();
        }
        if (path.startsWith("/api/v1/media/jobs/") && path.endsWith("/status")) {
            return appProperties.getRateLimit().getStatusPerMinute();
        }
        if (path.equals("/api/v1/support/contact")) {
            return appProperties.getRateLimit().getAuthPerMinute();
        }
        if (path.startsWith("/api/v1/admin-auth/")) {
            return appProperties.getRateLimit().getAuthPerMinute();
        }
        if (path.startsWith("/api/v1/auth/")) {
            return appProperties.getRateLimit().getAuthPerMinute();
        }
        return 0;
    }

    private String bucket(String path) {
        if (path.equals("/api/v1/billing/webhook")) {
            return "billing-webhook";
        }
        if (path.equals("/api/v1/media/video/frame")) {
            return "video-frame";
        }
        if (path.equals("/api/v1/media/image")) {
            return "process-image";
        }
        if (path.equals("/api/v1/media/video")) {
            return "process-video";
        }
        if (path.startsWith("/api/v1/media/jobs/") && path.endsWith("/status")) {
            return "job-status";
        }
        if (path.equals("/api/v1/support/contact")) {
            return "support-contact";
        }
        if (path.startsWith("/api/v1/admin-auth/")) {
            return "admin-auth";
        }
        if (path.startsWith("/api/v1/auth/")) {
            return "auth";
        }
        return "other";
    }

    private boolean consume(String key, int limit) {
        long minute = Instant.now().getEpochSecond() / 60L;
        if (counters.size() >= MAX_COUNTER_SIZE && !counters.containsKey(key)) {
            cleanupIfNeeded(minute);
            if (counters.size() >= MAX_COUNTER_SIZE && !counters.containsKey(key)) {
                return false;
            }
        }
        Counter counter = counters.compute(key, (k, existing) -> {
            if (existing == null || existing.minuteEpoch() != minute) {
                return new Counter(minute, new AtomicInteger(1));
            }
            existing.count().incrementAndGet();
            return existing;
        });
        cleanupIfNeeded(minute);
        return counter != null && counter.count().get() <= limit;
    }

    private void cleanupIfNeeded(long minute) {
        if (counters.size() < MAX_COUNTER_SIZE) {
            return;
        }
        counters.entrySet().removeIf(entry -> entry.getValue().minuteEpoch() < minute);
        if (counters.size() <= MAX_COUNTER_SIZE) {
            return;
        }
        int overflow = counters.size() - MAX_COUNTER_SIZE;
        Iterator<String> keyIt = counters.keySet().iterator();
        int removed = 0;
        while (keyIt.hasNext() && removed < overflow) {
            keyIt.next();
            keyIt.remove();
            removed++;
        }
    }

    private String clientIp(HttpServletRequest request) {
        if (appProperties.getRateLimit().isTrustForwardedFor()) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                String first = forwarded.split(",")[0].trim();
                if (!first.isBlank()) {
                    return first;
                }
            }
        }
        String remoteAddr = request.getRemoteAddr();
        return remoteAddr == null ? "unknown" : remoteAddr;
    }

    private String identityKey(HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated() && authentication.getPrincipal() instanceof CurrentUser currentUser) {
            Long userId = currentUser.getUserId();
            if (userId != null) {
                return "user:" + userId;
            }
        }
        return "ip:" + clientIp(request);
    }
}
