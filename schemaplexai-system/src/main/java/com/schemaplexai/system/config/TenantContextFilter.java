package com.schemaplexai.system.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.schemaplexai.common.constants.CommonConstants;
import com.schemaplexai.common.context.TenantContextHolder;
import com.schemaplexai.common.result.Result;
import com.schemaplexai.common.result.ResultCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Binds the gateway-forwarded tenant header to {@link TenantContextHolder} for
 * the duration of the request so the MyBatis-Plus tenant-line interceptor
 * scopes every query to the caller's tenant.
 *
 * <p>The {@code X-Tenant-Id} header is only trusted when the request also
 * carries an {@code X-Gateway-Trust-Token} matching
 * {@code integration.gateway.trust-token} (constant-time comparison). An empty
 * configuration rejects every request carrying a tenant header, so direct
 * access to port 8081 cannot forge a tenant. Requests without a tenant header
 * pass through untouched (login requests are whitelisted at the gateway which
 * strips the tenant header; {@code AuthService#login} binds the tenant from the
 * request body itself). The filter always clears the context when the request
 * completes.
 */
@Component
public class TenantContextFilter extends OncePerRequestFilter {

    private final byte[] expectedToken;
    private final ObjectMapper objectMapper;

    public TenantContextFilter(
            @Value(CommonConstants.GATEWAY_TRUST_TOKEN_PLACEHOLDER) String trustedToken,
            ObjectMapper objectMapper) {
        this.expectedToken = trustedToken == null
                ? new byte[0]
                : trustedToken.getBytes(StandardCharsets.UTF_8);
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        try {
            String tenantIdHeader = request.getHeader(CommonConstants.HEADER_TENANT_ID);
            if (tenantIdHeader != null && !tenantIdHeader.isBlank()) {
                if (!isTrusted(request.getHeader(CommonConstants.HEADER_GATEWAY_TRUST_TOKEN))) {
                    writeError(response, HttpServletResponse.SC_UNAUTHORIZED, ResultCode.UNAUTHORIZED);
                    return;
                }
                TenantContextHolder.setTenantId(tenantIdHeader.trim());
            }
            filterChain.doFilter(request, response);
        } finally {
            TenantContextHolder.clear();
        }
    }

    private boolean isTrusted(String suppliedToken) {
        if (expectedToken.length == 0 || suppliedToken == null) {
            return false;
        }
        return MessageDigest.isEqual(expectedToken, suppliedToken.getBytes(StandardCharsets.UTF_8));
    }

    private void writeError(HttpServletResponse response, int status, ResultCode code) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(objectMapper.writeValueAsString(Result.error(code)));
    }
}
