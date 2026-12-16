package com.schemaplexai.system.config;

import com.schemaplexai.common.constants.CommonConstants;
import com.schemaplexai.common.context.TenantContextHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TenantContextFilterTest {

    private final TenantContextFilter filter = new TenantContextFilter();

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    void doFilter_withTenantHeader_bindsContextDuringRequestAndClearsAfter() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(CommonConstants.HEADER_TENANT_ID)).thenReturn(" 1 ");
        HttpServletResponse response = mock(HttpServletResponse.class);
        AtomicReference<String> tenantSeenInChain = new AtomicReference<>();
        FilterChain chain = (req, res) -> tenantSeenInChain.set(TenantContextHolder.getTenantId());

        filter.doFilter(request, response, chain);

        assertThat(tenantSeenInChain.get()).isEqualTo("1");
        assertThat(TenantContextHolder.getTenantId()).isNull();
    }

    @Test
    void doFilter_withoutTenantHeader_leavesContextEmpty() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(CommonConstants.HEADER_TENANT_ID)).thenReturn(null);
        HttpServletResponse response = mock(HttpServletResponse.class);
        AtomicReference<String> tenantSeenInChain = new AtomicReference<>("unset");
        FilterChain chain = (req, res) -> tenantSeenInChain.set(TenantContextHolder.getTenantId());

        filter.doFilter(request, response, chain);

        assertThat(tenantSeenInChain.get()).isNull();
        assertThat(TenantContextHolder.getTenantId()).isNull();
    }

    @Test
    void doFilter_whenChainThrows_clearsContext() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(CommonConstants.HEADER_TENANT_ID)).thenReturn("1");
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = (req, res) -> {
            throw new IllegalStateException("boom");
        };

        assertThatThrownBy(() -> filter.doFilter(request, response, chain))
                .isInstanceOf(IllegalStateException.class);
        assertThat(TenantContextHolder.getTenantId()).isNull();
    }
}
