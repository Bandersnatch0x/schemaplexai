package com.schemaplexai.spec.security;

import com.schemaplexai.common.result.Result;
import com.schemaplexai.common.result.ResultCode;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Surfaces method-security failures ({@code @PreAuthorize}) as real HTTP
 * 401/403 with the {@code Result} JSON envelope.
 * <p>
 * Without this advice the shared catch-all
 * {@code GlobalExceptionHandler#handleAll(Exception)} in schemaplexai-common
 * swallows {@link AccessDeniedException} and answers HTTP 200 with business
 * code 500, which would tell clients a denial is a server error. Business
 * errors thrown by the service layer (e.g. immutable snapshot 403/409) keep
 * their existing HTTP 200 + {@code Result.code} semantics.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SpecSecurityExceptionHandler {

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Result<Void>> handleAccessDenied(AccessDeniedException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Result.error(ResultCode.FORBIDDEN));
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<Result<Void>> handleAuthentication(AuthenticationException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Result.error(ResultCode.UNAUTHORIZED));
    }
}
