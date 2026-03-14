package com.fatih.bgremover.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.List;

class ApiRateLimitFilterTest {
    private ApiRateLimitFilter filter;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties();
        AppProperties.RateLimit rateLimit = new AppProperties.RateLimit();
        rateLimit.setAuthPerMinute(1);
        rateLimit.setProcessPerMinute(1);
        rateLimit.setFrameExtractPerMinute(1);
        rateLimit.setWebhookPerMinute(1);
        properties.setRateLimit(rateLimit);
        filter = new ApiRateLimitFilter(properties);
    }

    @Test
    void authEndpoint_secondRequestWithinMinute_returns429() throws Exception {
        FilterChain okChain = (request, response) -> ((MockHttpServletResponse) response).setStatus(200);

        MockHttpServletRequest first = new MockHttpServletRequest("POST", "/api/v1/auth/google");
        first.setRemoteAddr("10.0.0.1");
        MockHttpServletResponse firstResp = new MockHttpServletResponse();
        filter.doFilter(first, firstResp, okChain);
        assertEquals(200, firstResp.getStatus());

        MockHttpServletRequest second = new MockHttpServletRequest("POST", "/api/v1/auth/google");
        second.setRemoteAddr("10.0.0.1");
        MockHttpServletResponse secondResp = new MockHttpServletResponse();
        filter.doFilter(second, secondResp, okChain);
        assertEquals(429, secondResp.getStatus());
    }

    @Test
    void unknownPath_isNotRateLimitedByFilter() throws Exception {
        FilterChain okChain = (request, response) -> ((MockHttpServletResponse) response).setStatus(200);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/users/me");
        req.setRemoteAddr("10.0.0.2");
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(req, res, okChain);

        assertEquals(200, res.getStatus());
    }

    @Test
    void forwardedFor_isIgnoredByDefault_andRemoteAddrBucketIsUsed() throws Exception {
        FilterChain okChain = (request, response) -> ((MockHttpServletResponse) response).setStatus(200);

        MockHttpServletRequest first = new MockHttpServletRequest("POST", "/api/v1/auth/google");
        first.setRemoteAddr("10.0.0.9");
        first.addHeader("X-Forwarded-For", "203.0.113.10");
        MockHttpServletResponse firstResp = new MockHttpServletResponse();
        filter.doFilter(first, firstResp, okChain);
        assertEquals(200, firstResp.getStatus());

        MockHttpServletRequest second = new MockHttpServletRequest("POST", "/api/v1/auth/google");
        second.setRemoteAddr("10.0.0.9");
        second.addHeader("X-Forwarded-For", "198.51.100.77");
        MockHttpServletResponse secondResp = new MockHttpServletResponse();
        filter.doFilter(second, secondResp, okChain);
        assertEquals(429, secondResp.getStatus());
    }

    @Test
    void processEndpoint_authenticatedUsers_onSameIp_getSeparateBuckets() throws Exception {
        FilterChain okChain = (request, response) -> ((MockHttpServletResponse) response).setStatus(200);

        try {
            MockHttpServletRequest first = new MockHttpServletRequest("POST", "/api/v1/media/image");
            first.setRemoteAddr("10.0.0.77");
            SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(new CurrentUser(1L, "a@example.com", "A"), null, List.of())
            );
            MockHttpServletResponse firstResp = new MockHttpServletResponse();
            filter.doFilter(first, firstResp, okChain);
            assertEquals(200, firstResp.getStatus());

            MockHttpServletRequest second = new MockHttpServletRequest("POST", "/api/v1/media/image");
            second.setRemoteAddr("10.0.0.77");
            SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(new CurrentUser(2L, "b@example.com", "B"), null, List.of())
            );
            MockHttpServletResponse secondResp = new MockHttpServletResponse();
            filter.doFilter(second, secondResp, okChain);
            assertEquals(200, secondResp.getStatus());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
