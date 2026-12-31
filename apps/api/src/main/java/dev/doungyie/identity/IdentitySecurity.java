package dev.doungyie.identity;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.security.oauth2.core.DefaultOAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
class IdentitySecurity {
    @Bean Clock clock() { return Clock.systemUTC(); }

    @Bean PasswordEncoder passwordEncoder() {
        return Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, ObjectProvider<IdentityService> services) throws Exception {
        AuthenticationEntryPoint unauthorized = (request, response, error) -> {
            response.setStatus(401);
            response.setHeader("WWW-Authenticate", "Bearer");
            response.setContentType("application/json");
            response.getWriter().write("{\"code\":\"UNAUTHORIZED\",\"requestId\":\"" + UUID.randomUUID() + "\"}");
        };
        // Only explicit Authorization headers are accepted. No cookies or browser-managed credentials.
        return http.csrf(csrf -> csrf.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/logout").authenticated()
                .requestMatchers("/api/v1/support/**").hasAuthority("SUPPORT")
                .requestMatchers(HttpMethod.POST, "/internal/release-due").permitAll()
                .requestMatchers(HttpMethod.GET, "/health").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/lookup", "/api/v1/challenges",
                    "/api/v1/challenges/*/verify", "/api/v1/challenges/*/answer", "/api/v1/reading-session/reports").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/reading-session", "/api/v1/reading-session/files/*").permitAll()
                .requestMatchers(HttpMethod.DELETE, "/api/v1/reading-session").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/verify",
                    "/api/v1/auth/login", "/api/v1/auth/forgot-password", "/api/v1/auth/reset-password").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/letters/*/publish").hasAuthority("VERIFIED")
                .anyRequest().hasAuthority("VERIFIED"))
            .exceptionHandling(errors -> errors.authenticationEntryPoint(unauthorized))
            .oauth2ResourceServer(server -> server.authenticationEntryPoint(unauthorized)
                .opaqueToken(opaque -> opaque.introspector(token -> {
                    var service = services.getIfAvailable();
                    if (service == null) throw new BadOpaqueTokenException("Invalid session");
                    var session = service.authenticate(token).orElseThrow(
                        () -> new BadOpaqueTokenException("Invalid session"));
                    String id = Long.toString(session.id());
                    return new DefaultOAuth2AuthenticatedPrincipal(id, Map.of("sub", id),
                        List.of(new SimpleGrantedAuthority(session.support() ? "SUPPORT" : "VERIFIED")));
                }))).build();
    }
}
