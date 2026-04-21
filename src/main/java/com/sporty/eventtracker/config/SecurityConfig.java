package com.sporty.eventtracker.config;

import com.sporty.eventtracker.security.ApiKeyAuthFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Security configuration — toggleable at startup via:
 *
 *   security.api-key.enabled=true   → all endpoints (except whitelist) require X-API-Key header
 *   security.api-key.enabled=false  → open access (default for local/dev)
 *
 * Environment-variable driven:
 *   SECURITY_ENABLED=true
 *   API_SECRET_KEY=your-secret-here
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    @Value("${security.api-key.enabled:false}")
    private boolean enabled;

    @Value("${security.api-key.header:X-API-Key}")
    private String headerName;

    @Value("${security.api-key.value:changeme-replace-in-production}")
    private String apiKeyValue;

    /** Paths that are always public regardless of security setting. */
    private static final String[] PUBLIC_PATHS = {
            "/actuator/health",
            "/actuator/info",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/api-docs/**",
            "/mock-api/**"
    };

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        // Common baseline: no CSRF (stateless API), no sessions
        http.csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS));

        if (enabled) {
            log.info("API Key security is ENABLED (header: {})", headerName);
            http.addFilterBefore(
                        new ApiKeyAuthFilter(headerName, apiKeyValue, PUBLIC_PATHS),
                        UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC_PATHS).permitAll()
                        .anyRequest().authenticated());
        } else {
            log.warn("API Key security is DISABLED — all endpoints are publicly accessible");
            http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        }

        return http.build();
    }
}
