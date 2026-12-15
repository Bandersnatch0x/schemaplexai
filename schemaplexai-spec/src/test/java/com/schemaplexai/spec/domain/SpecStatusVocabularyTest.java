package com.schemaplexai.spec.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SpecStatusVocabularyTest {

    @Test
    void draft_isEditable() {
        assertThat(SpecStatus.isEditable("draft")).isTrue();
    }

    @Test
    void uppercaseDraft_isNotEditable_requiresStatusMigration() {
        assertThat(SpecStatus.isEditable("DRAFT")).isFalse();
    }

    @Test
    void approved_isNotReviewable() {
        assertThat(SpecStatus.isReviewable("approved")).isFalse();
    }

    @Test
    void rejected_isTerminal_notEditableNotReviewable() {
        assertThat(SpecStatus.isEditable("rejected")).isFalse();
        assertThat(SpecStatus.isReviewable("rejected")).isFalse();
    }

    @Test
    void isReviewable_isTrueOnlyForInReview() {
        assertThat(SpecStatus.isReviewable("in_review")).isTrue();

        for (String status : new String[]{
                "draft", "approved", "published", "archived", "rejected",
                "IN_REVIEW", "", "unknown"}) {
            assertThat(SpecStatus.isReviewable(status))
                    .as("status %s", status)
                    .isFalse();
        }
        assertThat(SpecStatus.isReviewable(null)).isFalse();
    }

    @Test
    void isRollbackSource_acceptsActiveLifecycleStates() {
        for (String status : new String[]{"draft", "in_review", "approved", "published"}) {
            assertThat(SpecStatus.isRollbackSource(status))
                    .as("status %s", status)
                    .isTrue();
        }
    }

    @Test
    void isRollbackSource_rejectsTerminalNullAndUnknownStates() {
        for (String status : new String[]{
                "rejected", "archived", "DRAFT", "", "pending", "unknown"}) {
            assertThat(SpecStatus.isRollbackSource(status))
                    .as("status %s", status)
                    .isFalse();
        }
        assertThat(SpecStatus.isRollbackSource(null)).isFalse();
    }
}
