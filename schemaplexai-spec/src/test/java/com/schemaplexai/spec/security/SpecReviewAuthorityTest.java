package com.schemaplexai.spec.security;

import com.schemaplexai.common.exception.BaseException;
import com.schemaplexai.common.result.ResultCode;
import com.schemaplexai.spec.controller.SpecReviewController;
import com.schemaplexai.spec.entity.SfSpecReview;
import com.schemaplexai.spec.service.SpecReviewService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Review-authority guards (issue 925, plan §3.4 identity dual-source):
 * submitting a review needs {@code spec:review}, and the reviewer identity is
 * always the authenticated principal — there is no request parameter that can
 * name someone else.
 */
class SpecReviewAuthorityTest {

    private AnnotationConfigApplicationContext context;
    private SpecReviewService specReviewService;
    private SpecReviewController controller;

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigApplicationContext();
        context.register(TestSecurityConfig.class);
        context.registerBean("specReviewController", SpecReviewController.class,
                () -> new SpecReviewController(context.getBean(SpecReviewService.class)));
        context.refresh();
        specReviewService = context.getBean(SpecReviewService.class);
        controller = context.getBean(SpecReviewController.class);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        if (context != null) {
            context.close();
        }
    }

    private static Authentication principal(String userId, String... authorities) {
        List<SimpleGrantedAuthority> granted = Arrays.stream(authorities)
                .map(SimpleGrantedAuthority::new)
                .toList();
        TestingAuthenticationToken token = new TestingAuthenticationToken(userId, "n/a", granted);
        token.setAuthenticated(true);
        return token;
    }

    @Test
    void submit_deniedWithoutReviewAuthority() {
        SecurityContextHolder.getContext().setAuthentication(principal("7", SpecAuthorities.WRITE));

        assertThatThrownBy(() -> controller.submitReview(1L, "APPROVED", "ok",
                principal("7", SpecAuthorities.WRITE)))
                .isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(specReviewService);
    }

    @Test
    void reviewerId_comesFromPrincipal() {
        when(specReviewService.submitReview(1L, 42L, "APPROVED", "ok")).thenReturn(new SfSpecReview());
        SecurityContextHolder.getContext().setAuthentication(principal("42", SpecAuthorities.REVIEW));

        assertThatCode(() -> controller.submitReview(1L, "APPROVED", "ok",
                principal("42", SpecAuthorities.REVIEW)))
                .doesNotThrowAnyException();

        verify(specReviewService).submitReview(1L, 42L, "APPROVED", "ok");
    }

    @Test
    void nonNumericPrincipal_isRejectedAsUnauthorized() {
        SecurityContextHolder.getContext().setAuthentication(principal("alice", SpecAuthorities.REVIEW));

        assertThatThrownBy(() -> controller.submitReview(1L, "APPROVED", null,
                principal("alice", SpecAuthorities.REVIEW)))
                .isInstanceOf(BaseException.class)
                .extracting("code")
                .isEqualTo(ResultCode.UNAUTHORIZED.getCode());

        verifyNoInteractions(specReviewService);
    }

    @Test
    void unauthenticated_isDenied() {
        SecurityContextHolder.clearContext();

        assertThatThrownBy(() -> controller.submitReview(1L, "APPROVED", null, null))
                .isInstanceOf(org.springframework.security.core.AuthenticationException.class);
    }

    @Configuration
    @EnableMethodSecurity
    static class TestSecurityConfig {
        @Bean
        SpecReviewService specReviewService() {
            return mock(SpecReviewService.class);
        }
    }
}
