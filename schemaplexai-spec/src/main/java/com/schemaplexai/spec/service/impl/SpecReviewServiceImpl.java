package com.schemaplexai.spec.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.schemaplexai.common.exception.BaseException;
import com.schemaplexai.common.result.ResultCode;
import com.schemaplexai.spec.domain.SpecStatus;
import com.schemaplexai.spec.entity.SfSpec;
import com.schemaplexai.spec.entity.SfSpecReview;
import com.schemaplexai.spec.mapper.SfSpecMapper;
import com.schemaplexai.spec.mapper.SfSpecReviewMapper;
import com.schemaplexai.spec.service.SpecReviewService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Set;

@Slf4j
@Transactional(rollbackFor = Exception.class)
@Service
@RequiredArgsConstructor
public class SpecReviewServiceImpl extends ServiceImpl<SfSpecReviewMapper, SfSpecReview> implements SpecReviewService {

    /** Review decisions accepted from clients; anything else is a PARAM_ERROR. */
    private static final Set<String> ALLOWED_DECISIONS =
            Set.of("APPROVED", "REJECTED", "CHANGES_REQUESTED");

    private final SfSpecMapper specMapper;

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
        // Decision whitelist: only the three review decisions are accepted.
        // Unknown values are client errors, not silently stored review rows.
        String decision = status.toUpperCase(Locale.ROOT);
        if (!ALLOWED_DECISIONS.contains(decision)) {
            throw new BaseException(ResultCode.PARAM_ERROR,
                    "status must be one of APPROVED, REJECTED, CHANGES_REQUESTED; got: " + status);
        }
        SfSpec spec = specMapper.selectById(specId);
        if (spec == null) {
            throw new BaseException(ResultCode.SPEC_NOT_FOUND, "Spec not found: " + specId);
        }
        // Review gate: only drafts and in-review specs may receive a decision.
        // Checked before inserting the review row or touching the spec, so a
        // published/archived spec cannot be moved back or revived.
        if (!SpecStatus.isReviewable(spec.getStatus())) {
            throw new BaseException(ResultCode.FORBIDDEN,
                    "Spec " + specId + " is not reviewable in status " + spec.getStatus());
        }

        SfSpecReview review = new SfSpecReview();
        review.setSpecId(specId);
        review.setReviewerId(reviewerId);
        review.setStatus(status);
        review.setComment(comment);
        baseMapper.insert(review);

        // Map the review decision onto the spec lifecycle vocabulary
        // (draft / in_review / approved / published / archived).
        // The raw decision value is kept on sf_spec_review.status.
        if ("REJECTED".equals(decision) || "CHANGES_REQUESTED".equals(decision)) {
            spec.setStatus(SpecStatus.DRAFT);
            specMapper.updateById(spec);
        } else if ("APPROVED".equals(decision)) {
            spec.setStatus(SpecStatus.APPROVED);
            specMapper.updateById(spec);
        }

        log.info("Review submitted for spec {} by reviewer {} with status {}", specId, reviewerId, status);
        return review;
    }
}
