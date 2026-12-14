package com.schemaplexai.spec.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Proves the real servlet filter chain + method security semantics over HTTP:
 * a missing/invalid token is rejected at the authentication stage (HTTP 401),
 * a valid token without the required authority is rejected by method security
 * (HTTP 403), and both carry the {@code Result} JSON envelope.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:spec_http_security;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "jwt.secret=this-is-a-very-long-test-secret-for-spec"
})
@AutoConfigureMockMvc
class SpecHttpSecurityChainTest {

    private static final String SECRET = "this-is-a-very-long-test-secret-for-spec";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void businessEndpoint_withoutToken_returns401WithResultJson() throws Exception {
        mockMvc.perform(get("/spec/specs/1"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void businessEndpoint_withInvalidToken_returns401() throws Exception {
        mockMvc.perform(get("/spec/specs/1").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void writeEndpoint_withTokenLackingAuthority_returns403WithResultJson() throws Exception {
        // editor maps to spec:write only; deleting a spec needs spec:delete.
        String token = token("7", List.of("editor"));

        mockMvc.perform(delete("/spec/specs/1").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(403));
    }

    private static String token(String userId, List<String> roles) {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        return Jwts.builder()
                .subject(userId)
                .claim("tenantId", "1")
                .claim("roles", roles)
                .signWith(key)
                .compact();
    }
}
