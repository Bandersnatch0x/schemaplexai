package com.schemaplexai.system.security;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.schemaplexai.system.controller.AuthController;
import com.schemaplexai.system.controller.TenantController;
import com.schemaplexai.system.controller.UserController;
import com.schemaplexai.system.service.AuthService;
import com.schemaplexai.system.service.TenantService;
import com.schemaplexai.system.service.UserService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Proves the system servlet filter chain semantics over HTTP: public login and
 * tenant-list endpoints pass, business endpoints require a valid JWT (401 with
 * the {@code Result} JSON envelope otherwise).
 */
@WebMvcTest(
        controllers = {AuthController.class, TenantController.class, UserController.class},
        properties = "jwt.secret=this-is-a-very-long-test-secret-for-system")
@ContextConfiguration(classes = {
        SecurityConfig.class,
        JwtTokenProvider.class,
        AuthController.class,
        TenantController.class,
        UserController.class,
})
class SystemHttpSecurityChainTest {

    private static final String SECRET = "this-is-a-very-long-test-secret-for-system";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AuthService authService;

    @MockBean
    private TenantService tenantService;

    @MockBean
    private UserService userService;

    @Test
    void loginEndpoint_withoutToken_isPublic() throws Exception {
        when(authService.login("alice", "secret", "1"))
                .thenReturn(Map.of("accessToken", "tok"));

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\",\"password\":\"secret\",\"tenantId\":\"1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    void tenantListEndpoint_withoutToken_isPublic() throws Exception {
        when(tenantService.page(any())).thenReturn(new Page<>());

        mockMvc.perform(get("/system/tenants"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    void tenantWriteEndpoint_withoutToken_returns401() throws Exception {
        mockMvc.perform(post("/system/tenants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Tenant\",\"code\":\"T1\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void tenantDeleteEndpoint_withoutToken_returns401() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/system/tenants/1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void businessEndpoint_withoutToken_returns401WithResultJson() throws Exception {
        mockMvc.perform(get("/system/users"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void businessEndpoint_withInvalidToken_returns401() throws Exception {
        mockMvc.perform(get("/system/users").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void businessEndpoint_withValidToken_isAuthenticated() throws Exception {
        when(userService.page(any())).thenReturn(new Page<>());

        mockMvc.perform(get("/system/users").header("Authorization", "Bearer " + token("910001")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    private static String token(String tenantId) {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        return Jwts.builder()
                .subject("910001")
                .claim("tenantId", tenantId)
                .claim("username", "e2e_amber_user")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3600_000))
                .signWith(key)
                .compact();
    }
}
