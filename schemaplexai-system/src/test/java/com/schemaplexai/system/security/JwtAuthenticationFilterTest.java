package com.schemaplexai.system.security;

import com.schemaplexai.common.context.TenantContextHolder;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class JwtAuthenticationFilterTest {

    private static final String SECRET = "a]B@cD3fG6hI9kL2mN5oP8rS1tU4vW7xY0zA3bC6dE9fG2hI5kL8mN1oP4rS7tU0vW";

    private JwtTokenProvider jwtTokenProvider;
    private JwtAuthenticationFilter filter;

    @BeforeEach
    void setUp() {
        jwtTokenProvider = new JwtTokenProvider();
        ReflectionTestUtils.setField(jwtTokenProvider, "jwtSecret", SECRET);
        ReflectionTestUtils.setField(jwtTokenProvider, "jwtExpiration", 86400000L);
        filter = new JwtAuthenticationFilter(jwtTokenProvider);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
    }

    @Test
    void doFilter_validToken_authenticatesAndBindsTenantContext() throws Exception {
        String token = jwtTokenProvider.generateToken("910001", "910001", "e2e_amber_user");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<Authentication> authInChain = new AtomicReference<>();
        AtomicReference<String> tenantInChain = new AtomicReference<>();
        FilterChain chain = (req, res) -> {
            authInChain.set(SecurityContextHolder.getContext().getAuthentication());
            tenantInChain.set(TenantContextHolder.getTenantId());
        };

        filter.doFilter(request, response, chain);

        assertThat(authInChain.get()).isNotNull();
        assertThat(authInChain.get().isAuthenticated()).isTrue();
        assertThat(authInChain.get().getName()).isEqualTo("910001");
        assertThat(((Map<?, ?>) authInChain.get().getDetails()).get("tenantId")).isEqualTo("910001");
        assertThat(((Map<?, ?>) authInChain.get().getDetails()).get("username")).isEqualTo("e2e_amber_user");
        assertThat(tenantInChain.get()).isEqualTo("910001");
        // Context is cleared once the request completes.
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(TenantContextHolder.getTenantId()).isNull();
    }

    @Test
    void doFilter_missingAuthorizationHeader_passesThroughAnonymous() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<Object> authInChain = new AtomicReference<>("unset");
        FilterChain chain = (req, res) ->
                authInChain.set(SecurityContextHolder.getContext().getAuthentication());

        filter.doFilter(request, response, chain);

        assertThat(authInChain.get()).isNull();
        assertThat(TenantContextHolder.getTenantId()).isNull();
    }

    @Test
    void doFilter_invalidToken_passesThroughAnonymous() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer not-a-valid-jwt");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<Object> authInChain = new AtomicReference<>("unset");
        FilterChain chain = (req, res) ->
                authInChain.set(SecurityContextHolder.getContext().getAuthentication());

        filter.doFilter(request, response, chain);

        assertThat(authInChain.get()).isNull();
    }

    @Test
    void doFilter_expiredToken_passesThroughAnonymous() throws Exception {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        String expiredToken = Jwts.builder()
                .subject("user-1")
                .claim("tenantId", "tenant-1")
                .issuedAt(new Date(System.currentTimeMillis() - 120_000))
                .expiration(new Date(System.currentTimeMillis() - 60_000))
                .signWith(key)
                .compact();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + expiredToken);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<Object> authInChain = new AtomicReference<>("unset");
        FilterChain chain = (req, res) ->
                authInChain.set(SecurityContextHolder.getContext().getAuthentication());

        filter.doFilter(request, response, chain);

        assertThat(authInChain.get()).isNull();
    }

    @Test
    void doFilter_nonBearerAuthorizationHeader_passesThroughAnonymous() throws Exception {
        String token = jwtTokenProvider.generateToken("user-1", "tenant-1", "alice");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Basic " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<Object> authInChain = new AtomicReference<>("unset");
        FilterChain chain = (req, res) ->
                authInChain.set(SecurityContextHolder.getContext().getAuthentication());

        filter.doFilter(request, response, chain);

        assertThat(authInChain.get()).isNull();
    }

    @Test
    void doFilter_tokenWithoutSubject_passesThroughAnonymous() throws Exception {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        String tokenWithoutSubject = Jwts.builder()
                .claim("tenantId", "tenant-1")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3600_000))
                .signWith(key)
                .compact();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + tokenWithoutSubject);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<Object> authInChain = new AtomicReference<>("unset");
        FilterChain chain = (req, res) ->
                authInChain.set(SecurityContextHolder.getContext().getAuthentication());

        filter.doFilter(request, response, chain);

        assertThat(authInChain.get()).isNull();
    }

    @Test
    void doFilter_validTokenWithoutTenantClaim_authenticatesWithoutTenantContext() throws Exception {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        String token = Jwts.builder()
                .subject("user-1")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3600_000))
                .signWith(key)
                .compact();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<Authentication> authInChain = new AtomicReference<>();
        AtomicReference<String> tenantInChain = new AtomicReference<>("unset");
        FilterChain chain = (req, res) -> {
            authInChain.set(SecurityContextHolder.getContext().getAuthentication());
            tenantInChain.set(TenantContextHolder.getTenantId());
        };

        filter.doFilter(request, response, chain);

        assertThat(authInChain.get()).isNotNull();
        assertThat(authInChain.get().isAuthenticated()).isTrue();
        assertThat(tenantInChain.get()).isNull();
    }

    @Test
    void doFilter_whenChainThrows_clearsSecurityAndTenantContext() {
        String token = jwtTokenProvider.generateToken("user-1", "tenant-1", "alice");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
            throw new IllegalStateException("boom");
        };

        try {
            filter.doFilter(request, response, chain);
        } catch (Exception e) {
            assertThat(e).isInstanceOf(IllegalStateException.class);
        }

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(TenantContextHolder.getTenantId()).isNull();
    }
}
