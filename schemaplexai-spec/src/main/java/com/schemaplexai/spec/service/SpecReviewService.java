package com.schemaplexai.spec.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.schemaplexai.spec.entity.SfSpecReview;

public interface SpecReviewService extends IService<SfSpecReview> {

    SfSpecReview submitReview(Long specId, Long reviewerId, String status, String comment);

    /**
     * Delete a review record. The current effective decision of a spec (its
     * latest review) cannot be deleted: it is the evidence behind the spec's
     * state. A successful deletion writes an audit row.
     *
     * @param reviewId the review id
     * @return true when the row was deleted
     */
    boolean deleteReview(Long reviewId);
}
