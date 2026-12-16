package com.schemaplexai.system.security;

import com.schemaplexai.common.constants.CommonConstants;
import com.schemaplexai.common.context.TenantContextHolder;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Establishes the Spring Security {@link Authentication} for requests carrying
 * a signed JWT.
 *
 * <p>The API gateway validates the token and re-forwards it as
 * {@code Authorization: Bearer ...}; this filter re-validates the signature
 * locally (defence in depth — the service must not trust identity headers it
 * could receive without passing the gateway) and lifts the identity claims
 * into the {@code SecurityContext}:
 * <ul>
 *   <li>principal = userId (JWT subject)</li>
 *   <li>tenantId claim is also published to {@link TenantContextHolder} so
 *       direct calls to the service scope queries to the caller's tenant</li>
 * </ul>
 * Requests without a valid token stay anonymous; the authorization stage then
 * rejects protected endpoints with 401. Invalid tokens are ignored here rather
 * than rejected so public endpoints (login, tenant list) keep working when a
 * client presents a stale token.
 */
@Slf4j
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtTokenProvider jwtTokenProvider;

    public JwtAuthenticationFilter(JwtTokenProvider jwtTokenProvider) {
        this.jwtTokenProvider = jwtTokenProvider;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        try {
            buildAuthentication(request).ifPresent(authentication -> {
                SecurityContextHolder.getContext().setAuthentication(authentication);
                Object tenantId = ((Map<?, ?>) authentication.getDetails()).get("tenantId");
                if (tenantId instanceof String tenant && !tenant.isBlank()) {
                    TenantContextHolder.setTenantId(tenant);
                }
            });
            filterChain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
            TenantContextHolder.clear();
        }
    }

    /**
     * Visible for testing: validates the bearer token and builds the
     * authentication, or returns empty for a missing / invalid token.
     */
    Optional<Authentication> buildAuthentication(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(CommonConstants.TOKEN_PREFIX)) {
            return Optional.empty();
        }
        Claims claims;
        try {
            claims = jwtTokenProvider.parseToken(header.substring(CommonConstants.TOKEN_PREFIX.length()));
        } catch (Exception e) {
            log.debug("Rejecting invalid JWT: {}", e.getMessage());
            return Optional.empty();
        }
        String userId = claims.getSubject();
        if (userId == null || userId.isBlank()) {
            return Optional.empty();
        }
        String tenantId = claims.get("tenantId", String.class);
        String username = claims.get("username", String.class);

        UsernamePasswordAuthenticationToken authentication =
                UsernamePasswordAuthenticationToken.authenticated(userId, null, List.of());
        Map<String, String> details = new HashMap<>();
        details.put("tenantId", tenantId == null ? "" : tenantId);
        details.put("username", username == null ? "" : username);
        authentication.setDetails(details);
        return Optional.of(authentication);
    }
}
