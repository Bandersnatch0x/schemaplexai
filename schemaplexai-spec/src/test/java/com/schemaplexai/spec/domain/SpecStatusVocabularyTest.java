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
}
