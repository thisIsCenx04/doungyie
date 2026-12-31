package dev.doungyie.identity;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
@Profile("mysql")
class IdentityThrottle {
    // Single-instance development limit. Use the socket address, never a client-supplied header.
    private final Map<String, Integer> attempts = new HashMap<>();
    private long minute;

    private synchronized boolean allow(String source, long currentMinute) {
        if (minute != currentMinute) {
            minute = currentMinute;
            attempts.clear();
        }
        return attempts.merge(source, 1, Integer::sum) <= 30;
    }

    @Bean
    FilterRegistrationBean<OncePerRequestFilter> identityRateLimit(Clock clock) {
        var filter = new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                    FilterChain chain) throws ServletException, IOException {
                long seconds = clock.instant().getEpochSecond();
                String group = request.getServletPath().startsWith("/api/v1/auth/") ? "auth:" : "guest:";
                if (allow(group + request.getRemoteAddr(), seconds / 60)) {
                    chain.doFilter(request, response);
                    return;
                }
                response.setStatus(429);
                response.setHeader("Retry-After", Long.toString(60 - seconds % 60));
                response.setContentType("application/json");
                response.getWriter().write("{\"code\":\"RATE_LIMITED\",\"requestId\":\"" + UUID.randomUUID() + "\"}");
            }
        };
        var registration = new FilterRegistrationBean<OncePerRequestFilter>(filter);
        registration.addUrlPatterns("/api/v1/auth/*", "/api/v1/me/delete", "/api/v1/me/export", "/api/v1/lookup", "/api/v1/challenges/*");
        return registration;
    }
}
