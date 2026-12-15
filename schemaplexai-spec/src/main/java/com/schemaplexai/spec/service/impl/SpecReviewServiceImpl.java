package com.schemaplexai.spec.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.schemaplexai.common.exception.BaseException;
import com.schemaplexai.common.result.ResultCode;
import com.schemaplexai.spec.domain.SpecStatus;
import com.schemaplexai.spec.entity.SfSpec;
import com.schemaplexai.spec.entity.SfSpecReview;
import com.schemaplexai.spec.mapper.SfSpecMapper;
import com.schemaplexai.spec.mapper.SfSpecReviewMapper;
import com.schemaplexai.spec.service.SpecChangeTracker;
import com.schemaplexai.spec.service.SpecReviewService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Slf4j
@Transactional(rollbackFor = Exception.class)
@Service
@RequiredArgsConstructor
public class SpecReviewServiceImpl extends ServiceImpl<SfSpecReviewMapper, SfSpecReview> implements SpecReviewService {

    private static final String DECISION_APPROVED = "APPROVED";
    private static final String DECISION_CHANGES_REQUESTED = "CHANGES_REQUESTED";
    private static final String DECISION_REJECTED = "REJECTED";
    private static final String SPEC_PREFIX = "Spec ";

    private final SfSpecMapper specMapper;
    private final SpecChangeTracker changeTracker;

    @Override
    public SfSpecReview submitReview(Long specId, Long reviewerId, String status, String comment) {
        if (specId == null) {
            throw new BaseException(ResultCode.PARAM_ERROR, "specId is required");
        }
        if (reviewerId == null) {
            throw new BaseException(ResultCode.PARAM_ERROR, "reviewerId is required");
        }
        if (status == null || status.isBlank()) {
            throw new BaseException(ResultCode.PARAM_ERROR, "status is required");
        }
        String decision = status.trim().toUpperCase(Locale.ROOT);
        if (!DECISION_APPROVED.equals(decision)
                && !DECISION_CHANGES_REQUESTED.equals(decision)
                && !DECISION_REJECTED.equals(decision)) {
            // §4.1 defines exactly three decisions; anything else is a client
            // error, not a silently-passing fourth branch (B2 whitelist).
            throw new BaseException(ResultCode.PARAM_ERROR,
                    "Unsupported review decision: " + status
                            + " (expected APPROVED / CHANGES_REQUESTED / REJECTED)");
        }
        SfSpec spec = specMapper.selectById(specId);
        if (spec == null) {
            throw new BaseException(ResultCode.SPEC_NOT_FOUND, "Spec not found: " + specId);
        }
        // Review gate (B2 + §4.1): only specs that are in_review may receive a
        // decision; drafts must first transition via submitForReview. Checked
        // before inserting the review row or touching the spec, so a
        // draft/published/archived/rejected spec cannot be reviewed or revived.
        if (!SpecStatus.isReviewable(spec.getStatus())) {
            throw new BaseException(ResultCode.FORBIDDEN,
                    SPEC_PREFIX + specId + " cannot be reviewed in status " + spec.getStatus()
                            + "; it must be in_review first (submit it for review)");
        }

        SfSpecReview review = new SfSpecReview();
        review.setSpecId(specId);
        review.setReviewerId(reviewerId);
        // Store the normalized decision (§4.2 vocabulary), not the raw casing.
        review.setStatus(decision);
        review.setComment(comment);
        baseMapper.insert(review);

        // Map the review decision onto the spec lifecycle. The three branches
        // are independent (spec-management §4.1):
        //   APPROVED          -> approved   (通过发布: eligible to publish)
        //   CHANGES_REQUESTED -> draft      (返回修改: back to editing)
        //   REJECTED          -> rejected   (结束流程: terminal, not editable,
        //                                    not re-reviewable)
        SfSpec before = SpecChangeTracker.snapshot(spec);
        switch (decision) {
            case DECISION_APPROVED -> spec.setStatus(SpecStatus.APPROVED);
            case DECISION_CHANGES_REQUESTED -> spec.setStatus(SpecStatus.DRAFT);
            case DECISION_REJECTED -> spec.setStatus(SpecStatus.REJECTED);
            default -> throw new IllegalStateException("unreachable decision " + decision);
        }
        int rows = specMapper.updateById(spec);
        if (rows == 0) {
            throw new BaseException(ResultCode.CONFLICT,
                    SPEC_PREFIX + specId + " was modified concurrently; reload and retry");
        }
        changeTracker.recordUpdate(before, spec, null);

        log.info("Review submitted for spec {} by reviewer {} with decision {}", specId, reviewerId, decision);
        return review;
    }

    @Override
    public boolean deleteReview(Long reviewId) {
        if (reviewId == null) {
            throw new BaseException(ResultCode.PARAM_ERROR, "reviewId is required");
        }
        SfSpecReview review = baseMapper.selectById(reviewId);
        if (review == null) {
            throw new BaseException(ResultCode.NOT_FOUND, "Review not found: " + reviewId);
        }
        if (isEffectiveDecision(review)) {
            throw new BaseException(ResultCode.FORBIDDEN,
                    "Review " + reviewId + " is the current effective decision for spec "
                            + review.getSpecId()
                            + " and cannot be deleted; submit a new review decision instead");
        }
        int rows = baseMapper.deleteById(reviewId);
        if (rows == 0) {
            throw new BaseException(ResultCode.CONFLICT,
                    "Review " + reviewId + " was modified concurrently; reload and retry");
        }
        changeTracker.recordReviewDeletion(review.getSpecId(), reviewId, review.getStatus());
        log.info("Deleted review {} of spec {}", reviewId, review.getSpecId());
        return true;
    }

    /**
     * The current effective decision is the latest (non-deleted) review row of
     * the spec. Deleting it would erase the evidence behind the spec's state
     * while leaving the state in place.
     */
    private boolean isEffectiveDecision(SfSpecReview review) {
        LambdaQueryWrapper<SfSpecReview> latest = new LambdaQueryWrapper<>();
        latest.eq(SfSpecReview::getSpecId, review.getSpecId())
                .orderByDesc(SfSpecReview::getCreatedAt)
                .orderByDesc(SfSpecReview::getId)
                .last("LIMIT 1");
        SfSpecReview effective = baseMapper.selectOne(latest);
        return effective != null && review.getId().equals(effective.getId());
    }
}
