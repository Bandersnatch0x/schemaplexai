package com.schemaplexai.system.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.schemaplexai.common.constants.CommonConstants;
import com.schemaplexai.common.context.TenantContextHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TenantContextFilterTest {

    private static final String TRUST_TOKEN = "shared-secret";

    private final TenantContextFilter filter =
            new TenantContextFilter(TRUST_TOKEN, new ObjectMapper());

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    void doFilter_withTenantHeaderAndValidTrustToken_bindsContextDuringRequestAndClearsAfter() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(CommonConstants.HEADER_TENANT_ID)).thenReturn(" 1 ");
        when(request.getHeader(CommonConstants.HEADER_GATEWAY_TRUST_TOKEN)).thenReturn(TRUST_TOKEN);
        HttpServletResponse response = mock(HttpServletResponse.class);
        AtomicReference<String> tenantSeenInChain = new AtomicReference<>();
        FilterChain chain = (req, res) -> tenantSeenInChain.set(TenantContextHolder.getTenantId());

        filter.doFilter(request, response, chain);

        assertThat(tenantSeenInChain.get()).isEqualTo("1");
        assertThat(TenantContextHolder.getTenantId()).isNull();
    }

    @Test
    void doFilter_withTenantHeaderAndMissingTrustToken_returnsUnauthorizedAndLeavesContextEmpty() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(CommonConstants.HEADER_TENANT_ID)).thenReturn("1");
        when(request.getHeader(CommonConstants.HEADER_GATEWAY_TRUST_TOKEN)).thenReturn(null);
        HttpServletResponse response = mock(HttpServletResponse.class);
        StringWriter body = new StringWriter();
        when(response.getWriter()).thenReturn(new PrintWriter(body));
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(response).setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        verify(chain, never()).doFilter(request, response);
        assertThat(body.toString()).contains("\"code\":401");
        assertThat(TenantContextHolder.getTenantId()).isNull();
    }

    @Test
    void doFilter_withTenantHeaderAndWrongTrustToken_returnsUnauthorizedAndLeavesContextEmpty() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(CommonConstants.HEADER_TENANT_ID)).thenReturn("1");
        when(request.getHeader(CommonConstants.HEADER_GATEWAY_TRUST_TOKEN)).thenReturn("wrong-token");
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getWriter()).thenReturn(new PrintWriter(new StringWriter()));
        AtomicReference<String> tenantSeenInChain = new AtomicReference<>("unset");
        FilterChain chain = (req, res) -> tenantSeenInChain.set(TenantContextHolder.getTenantId());

        filter.doFilter(request, response, chain);

        verify(response).setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        assertThat(tenantSeenInChain.get()).isEqualTo("unset");
        assertThat(TenantContextHolder.getTenantId()).isNull();
    }

    @Test
    void doFilter_withoutTenantHeader_passesThroughWithoutTrustToken() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(CommonConstants.HEADER_TENANT_ID)).thenReturn(null);
        when(request.getHeader(CommonConstants.HEADER_GATEWAY_TRUST_TOKEN)).thenReturn(null);
        HttpServletResponse response = mock(HttpServletResponse.class);
        AtomicReference<String> tenantSeenInChain = new AtomicReference<>("unset");
        FilterChain chain = (req, res) -> tenantSeenInChain.set(TenantContextHolder.getTenantId());

        filter.doFilter(request, response, chain);

        assertThat(tenantSeenInChain.get()).isNull();
        assertThat(TenantContextHolder.getTenantId()).isNull();
        verify(response, never()).setStatus(HttpServletResponse.SC_UNAUTHORIZED);
    }

    @Test
    void doFilter_whenTokenNotConfigured_rejectsTenantHeader() throws Exception {
        TenantContextFilter unconfigured = new TenantContextFilter("", new ObjectMapper());
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(CommonConstants.HEADER_TENANT_ID)).thenReturn("1");
        when(request.getHeader(CommonConstants.HEADER_GATEWAY_TRUST_TOKEN)).thenReturn("anything");
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getWriter()).thenReturn(new PrintWriter(new StringWriter()));
        FilterChain chain = mock(FilterChain.class);

        unconfigured.doFilter(request, response, chain);

        verify(response).setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        verify(chain, never()).doFilter(request, response);
        assertThat(TenantContextHolder.getTenantId()).isNull();
    }

    @Test
    void doFilter_whenChainThrows_clearsContext() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(CommonConstants.HEADER_TENANT_ID)).thenReturn("1");
        when(request.getHeader(CommonConstants.HEADER_GATEWAY_TRUST_TOKEN)).thenReturn(TRUST_TOKEN);
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = (req, res) -> {
            throw new IllegalStateException("boom");
        };

        assertThatThrownBy(() -> filter.doFilter(request, response, chain))
                .isInstanceOf(IllegalStateException.class);
        assertThat(TenantContextHolder.getTenantId()).isNull();
    }
}
