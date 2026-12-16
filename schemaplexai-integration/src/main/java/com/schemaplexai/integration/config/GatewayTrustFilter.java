package com.schemaplexai.integration.config;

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
 * 网关受信标记校验。
 *
 * <p>integration 服务没有独立的认证链路，必须兼容网关按头注入租户。
 * 请求只有携带与 {@code integration.gateway.trust-token} 一致且常量时间比较通过的
 * {@code X-Gateway-Trust-Token} 标记时，才允许依据 {@code X-Tenant-Id} 绑定
 * {@link TenantContextHolder}。配置项未设置时一律拒绝，避免直连 8088 伪造租户。
 * 请求结束后无论成功与否都清理线程本地租户上下文。
 */
@Component
public class GatewayTrustFilter extends OncePerRequestFilter {

    private final byte[] expectedToken;
    private final ObjectMapper objectMapper;

    public GatewayTrustFilter(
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
                String tenantId = tenantIdHeader.trim();
                String existingTenantId = TenantContextHolder.getTenantId();
                if (existingTenantId != null && !existingTenantId.isBlank()
                        && !existingTenantId.equals(tenantId)) {
                    writeError(response, HttpServletResponse.SC_FORBIDDEN, ResultCode.FORBIDDEN);
                    return;
                }
                TenantContextHolder.setTenantId(tenantId);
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
