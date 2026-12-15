package com.schemaplexai.spec.controller;

import com.schemaplexai.common.exception.BaseException;
import com.schemaplexai.common.page.PageParam;
import com.schemaplexai.common.result.Result;
import com.schemaplexai.common.result.ResultCode;
import com.schemaplexai.model.dto.PageResult;
import com.schemaplexai.spec.entity.SfSpecReview;
import com.schemaplexai.spec.security.SpecAuthorities;
import com.schemaplexai.spec.service.SpecReviewService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/**
 * Review endpoints (issue 925).
 * <p>
 * Review decisions are append-only: the raw {@code POST /spec/reviews} and
 * {@code PUT /spec/reviews/{id}} endpoints were removed because they could
 * insert an arbitrary status or rewrite a past decision without going through
 * the lifecycle state machine. {@code POST /spec/reviews/submit} is the single
 * entry point, and the reviewer identity comes from the authenticated
 * principal — never from a request parameter.
 */
@RestController
@RequestMapping("/spec/reviews")
@RequiredArgsConstructor
@Tag(name = "规格评审管理")
public class SpecReviewController {

    private final SpecReviewService specReviewService;

    @Operation(summary = "删除规格评审（当前生效决策不可删除；删除写入审计）")
    @DeleteMapping("/{id}")
    @PreAuthorize(SpecAuthorities.HAS_REVIEW)
    public Result<Boolean> delete(@PathVariable Long id) {
        return Result.success(specReviewService.deleteReview(id));
    }

    @Operation(summary = "获取规格评审详情")
    @GetMapping("/{id}")
    public Result<SfSpecReview> get(@PathVariable Long id) {
        SfSpecReview review = specReviewService.getById(id);
        if (review == null) {
            return Result.error(ResultCode.NOT_FOUND);
        }
        return Result.success(review);
    }

    @Operation(summary = "分页查询规格评审")
    @GetMapping("/page")
    public Result<PageResult<SfSpecReview>> page(PageParam pageParam) {
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<SfSpecReview> page = specReviewService.page(
                new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(pageParam.getCurrent(), pageParam.getSize()));
        return Result.success(PageResult.of(page.getRecords(), page.getTotal(), pageParam.getCurrent(), pageParam.getSize()));
    }

    @Operation(summary = "提交规格评审（仅 in_review 可评审，draft 需先调用 POST /spec/specs/{id}/submit-review；APPROVED/CHANGES_REQUESTED/REJECTED，REJECTED 为终态）")
    @PostMapping("/submit")
    @PreAuthorize(SpecAuthorities.HAS_REVIEW)
    public Result<SfSpecReview> submitReview(@RequestParam Long specId,
                                              @RequestParam String status,
                                              @RequestParam(required = false) String comment,
                                              Authentication authentication) {
        return Result.success(
                specReviewService.submitReview(specId, reviewerId(authentication), status, comment));
    }

    /**
     * Reviewer identity is the authenticated principal (the JWT subject set by
     * {@code GatewayAuthFilter}); a caller cannot submit a decision under
     * someone else's id. Non-numeric subjects cannot be mapped onto the
     * {@code BIGINT reviewer_id} column and are rejected as unauthorized.
     */
    private static Long reviewerId(Authentication authentication) {
        if (authentication == null
                || authentication instanceof AnonymousAuthenticationToken
                || !authentication.isAuthenticated()) {
            throw new BaseException(ResultCode.UNAUTHORIZED, "authentication is required");
        }
        String principal = String.valueOf(authentication.getPrincipal());
        try {
            return Long.valueOf(principal.trim());
        } catch (NumberFormatException e) {
            throw new BaseException(ResultCode.UNAUTHORIZED,
                    "authenticated principal is not a numeric user id: " + principal);
        }
    }
}
