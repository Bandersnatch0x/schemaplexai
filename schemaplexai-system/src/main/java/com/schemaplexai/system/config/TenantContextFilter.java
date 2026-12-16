package com.schemaplexai.system.config;

import com.schemaplexai.common.constants.CommonConstants;
import com.schemaplexai.common.context.TenantContextHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Binds the gateway-forwarded tenant header to {@link TenantContextHolder} for
 * the duration of the request so the MyBatis-Plus tenant-line interceptor
 * scopes every query to the caller's tenant.
 *
 * <p>Login requests are whitelisted at the gateway, which strips
 * {@code X-Tenant-Id}; {@code AuthService#login} therefore binds the tenant from
 * the request body itself. Requests without a tenant header leave the context
 * untouched and the filter always clears it when the request completes.
 */
@Component
public class TenantContextFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        try {
            String tenantId = request.getHeader(CommonConstants.HEADER_TENANT_ID);
            if (StringUtils.hasText(tenantId)) {
                TenantContextHolder.setTenantId(tenantId.trim());
            }
            filterChain.doFilter(request, response);
        } finally {
            TenantContextHolder.clear();
        }
    }
}
