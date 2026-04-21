package com.sporty.eventtracker.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Reads the configured API key header on each request.
 * On success: populates SecurityContext with an authenticated principal.
 * On failure: returns 401 JSON immediately, request does not proceed.
 *
 * Whitelisted paths (PUBLIC_PATHS from SecurityConfig) are skipped entirely
 * via shouldNotFilter() — the filter never runs for them, so no key is required.
 * This is important because the filter executes BEFORE Spring Security's
 * authorizeHttpRequests rules, so without shouldNotFilter() the whitelist
 * .permitAll() rules would never be reached for unauthenticated requests.
 *
 * Not a Spring @Component — instantiated explicitly in SecurityConfig
 * only when security.api-key.enabled=true.
 */
public class ApiKeyAuthFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(ApiKeyAuthFilter.class);
    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();

    private final String headerName;
    private final String expectedKey;
    private final String[] publicPaths;

    public ApiKeyAuthFilter(String headerName, String expectedKey, String[] publicPaths) {
        this.headerName = headerName;
        this.expectedKey = expectedKey;
        this.publicPaths = publicPaths;
    }

    /**
     * Skip this filter entirely for whitelisted paths.
     * Spring calls this before doFilterInternal — returning true means
     * the filter chain continues without any key check.
     *
     * Note: getServletPath() returns "" in MockMvc (Spring Test), so we fall back
     * to getRequestURI() which works correctly in both real and test environments.
     */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        if (path == null || path.isEmpty()) {
            path = request.getRequestURI();
        }
        for (String pattern : publicPaths) {
            if (PATH_MATCHER.match(pattern, path)) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String provided = request.getHeader(headerName);

        if (expectedKey.equals(provided)) {
            var auth = new UsernamePasswordAuthenticationToken(
                    "api-client", null,
                    List.of(new SimpleGrantedAuthority("ROLE_API")));
            SecurityContextHolder.getContext().setAuthentication(auth);
            chain.doFilter(request, response);
        } else {
            log.warn("Rejected request to {} — missing or invalid API key", request.getRequestURI());
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("""
                    {"title":"Unauthorized","detail":"Missing or invalid API key. Provide it via '%s' header."}
                    """.formatted(headerName));
        }
    }
}
