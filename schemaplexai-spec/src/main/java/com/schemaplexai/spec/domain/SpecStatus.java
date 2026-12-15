package com.schemaplexai.spec.domain;

/**
 * Spec lifecycle status vocabulary (sf_spec.status, VARCHAR(32)).
 * <p>
 * Unified lowercase vocabulary:
 * draft / in_review / approved / published / archived / rejected.
 * <p>
 * State machine:
 * <ul>
 *   <li>draft → in_review via {@code submitForReview} (only drafts may be submitted)</li>
 *   <li>in_review → approved / draft / rejected via a review decision</li>
 *   <li>approved → published via {@code publishSpec}</li>
 *   <li>any non-terminal state → archived via {@code archiveSpec}</li>
 *   <li>draft / in_review / approved / published → draft via {@code rollbackSpec}</li>
 * </ul>
 * Only {@link #DRAFT} is editable (spec-management §3.1 "可编辑" column); every
 * other state rejects content edits until the document re-enters draft.
 * {@link #REJECTED} and {@link #ARCHIVED} are terminal states: neither may
 * be reviewed or used as a rollback source. {@link #REJECTED} is produced by
 * the REJECTED review decision (spec-management §4.1 "结束流程") and is
 * deliberately distinct from both {@link #DRAFT} (changes requested) and
 * {@link #ARCHIVED}.
 */
public final class SpecStatus {

    public static final String DRAFT = "draft";
    public static final String IN_REVIEW = "in_review";
    public static final String APPROVED = "approved";
    public static final String PUBLISHED = "published";
    public static final String ARCHIVED = "archived";
    /** Terminal state: the review flow ended in rejection (§4.1 结束流程). */
    public static final String REJECTED = "rejected";

    private SpecStatus() {
    }

    /**
     * Only drafts may be edited. Any other lifecycle state (in_review,
     * approved, published, archived, rejected) rejects updates.
     */
    public static boolean isEditable(String status) {
        return DRAFT.equals(status);
    }

    /**
     * A review decision may only be applied to a spec that is in review.
     * Drafts must first transition to {@link #IN_REVIEW} via
     * {@code submitForReview}; terminal states — approved, published,
     * archived, rejected — reject further review submissions so a REJECTED
     * flow genuinely ends instead of being silently re-opened.
     */
    public static boolean isReviewable(String status) {
        return IN_REVIEW.equals(status);
    }

    /**
     * A rollback may only start from an active lifecycle state: draft,
     * in_review, approved or published. Terminal states ({@link #REJECTED},
     * {@link #ARCHIVED}) and null/unknown values are rejected.
     */
    public static boolean isRollbackSource(String status) {
        return DRAFT.equals(status)
                || IN_REVIEW.equals(status)
                || APPROVED.equals(status)
                || PUBLISHED.equals(status);
    }
}
