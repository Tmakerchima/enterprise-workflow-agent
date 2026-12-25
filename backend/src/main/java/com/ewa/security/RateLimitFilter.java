package com.ewa.security;

import com.ewa.common.ErrorResponse;
import com.ewa.config.AppProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();
    private volatile Integer overrideRpm;

    public RateLimitFilter(AppProperties appProperties, ObjectMapper objectMapper) {
        this.appProperties = appProperties;
        this.objectMapper = objectMapper;
    }

    public void setOverrideRpm(Integer rpm) {
        this.overrideRpm = rpm;
        this.buckets.clear();
    }

    public void clearBuckets() {
        this.buckets.clear();
    }

    public int getEffectiveRpm() {
        return overrideRpm != null ? overrideRpm : appProperties.getRateLimit().getRequestsPerMinute();
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        if (!appProperties.getRateLimit().isEnabled()) {
            filterChain.doFilter(request, response);
            return;
        }
        String uri = request.getRequestURI();
        if ("/api/v1/health".equals(uri) || "/actuator/health".equals(uri)) {
            filterChain.doFilter(request, response);
            return;
        }

        int limit = Math.max(1, getEffectiveRpm());
        String key = resolveBucketKey(request);
        long currentMinute = System.currentTimeMillis() / 60_000L;

        Bucket bucket = buckets.compute(key, (k, existing) -> {
            if (existing == null || existing.minuteWindow != currentMinute) {
                return new Bucket(currentMinute, new AtomicInteger(1));
            }
            existing.count.incrementAndGet();
            return existing;
        });

        int used = bucket.count.get();
        int remaining = Math.max(0, limit - used);
        response.setHeader("X-RateLimit-Limit", String.valueOf(limit));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(remaining));

        if (used > limit) {
            response.setStatus(429);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            ErrorResponse err = ErrorResponse.of(
                    429,
                    "Too Many Requests",
                    "API rate limit exceeded (" + limit + " requests/min). Please retry shortly.",
                    uri,
                    "RATE_LIMIT_EXCEEDED"
            );
            objectMapper.writeValue(response.getWriter(), err);
            return;
        }

        filterChain.doFilter(request, response);
    }

    private String resolveBucketKey(HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser user) {
            return "user:" + user.userId();
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return "ip:" + forwarded.split(",")[0].trim();
        }
        return "ip:" + request.getRemoteAddr();
    }

    private record Bucket(long minuteWindow, AtomicInteger count) {
    }
}
