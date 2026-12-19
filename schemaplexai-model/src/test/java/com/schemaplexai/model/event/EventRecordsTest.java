package com.schemaplexai.model.event;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Event records")
class EventRecordsTest {

    private static final UUID EVENT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final Instant OCCURRED_AT = Instant.parse("2026-01-02T03:04:05Z");

    @Test
    @DisplayName("ApprovalDecisionEvent carries decision payload")
    void approvalDecisionEventCarriesPayload() {
        ApprovalDecisionEvent event = new ApprovalDecisionEvent(
                EVENT_ID, 10L, "APPROVE", "approver-1", "looks good", OCCURRED_AT, 2, 1);

        assertThat(event.ticketId()).isEqualTo(EVENT_ID);
        assertThat(event.executionId()).isEqualTo(10L);
        assertThat(event.action()).isEqualTo("APPROVE");
        assertThat(event.approverId()).isEqualTo("approver-1");
        assertThat(event.reason()).isEqualTo("looks good");
        assertThat(event.decidedAt()).isEqualTo(OCCURRED_AT);
        assertThat(event.decisionVersion()).isEqualTo(2);
        assertThat(event.expectedExecutionVersion()).isEqualTo(1);

        ApprovalDecisionEvent same = new ApprovalDecisionEvent(
                EVENT_ID, 10L, "APPROVE", "approver-1", "looks good", OCCURRED_AT, 2, 1);
        assertThat(event).isEqualTo(same).hasSameHashCodeAs(same);
        assertThat(event).isNotEqualTo(new ApprovalDecisionEvent(
                EVENT_ID, 10L, "REJECT", "approver-1", "looks good", OCCURRED_AT, 2, 1));
    }

    @Test
    @DisplayName("ApprovalRequestEvent carries request payload")
    void approvalRequestEventCarriesPayload() {
        ApprovalRequestEvent event = new ApprovalRequestEvent(
                EVENT_ID, 10L, 1L, 2L, 3, "TOOL_CALL", "HIGH", "deploy service", 4, OCCURRED_AT);

        assertThat(event.approvalRequestId()).isEqualTo(EVENT_ID);
        assertThat(event.executionId()).isEqualTo(10L);
        assertThat(event.tenantId()).isEqualTo(1L);
        assertThat(event.agentId()).isEqualTo(2L);
        assertThat(event.triggeringSeq()).isEqualTo(3);
        assertThat(event.requestType()).isEqualTo("TOOL_CALL");
        assertThat(event.riskLevel()).isEqualTo("HIGH");
        assertThat(event.actionDescription()).isEqualTo("deploy service");
        assertThat(event.executionVersionAtPause()).isEqualTo(4);
        assertThat(event.createdAt()).isEqualTo(OCCURRED_AT);

        ApprovalRequestEvent same = new ApprovalRequestEvent(
                EVENT_ID, 10L, 1L, 2L, 3, "TOOL_CALL", "HIGH", "deploy service", 4, OCCURRED_AT);
        assertThat(event).isEqualTo(same).hasSameHashCodeAs(same);
        assertThat(event).isNotEqualTo(new ApprovalRequestEvent(
                EVENT_ID, 10L, 1L, 2L, 3, "TOOL_CALL", "LOW", "deploy service", 4, OCCURRED_AT));
    }

    @Test
    @DisplayName("CostRecordedEvent carries cost payload")
    void costRecordedEventCarriesPayload() {
        CostRecordedEvent event = new CostRecordedEvent(
                EVENT_ID, 10L, 1L, 2L, "claude-sonnet-5-5", "anthropic", "CHAT",
                100L, 50L, 150L, new BigDecimal("0.0123"), "USD", OCCURRED_AT);

        assertThat(event.eventId()).isEqualTo(EVENT_ID);
        assertThat(event.executionId()).isEqualTo(10L);
        assertThat(event.tenantId()).isEqualTo(1L);
        assertThat(event.agentId()).isEqualTo(2L);
        assertThat(event.modelName()).isEqualTo("claude-sonnet-5-5");
        assertThat(event.provider()).isEqualTo("anthropic");
        assertThat(event.requestType()).isEqualTo("CHAT");
        assertThat(event.inputTokens()).isEqualTo(100L);
        assertThat(event.outputTokens()).isEqualTo(50L);
        assertThat(event.totalTokens()).isEqualTo(150L);
        assertThat(event.costAmount()).isEqualByComparingTo("0.0123");
        assertThat(event.currency()).isEqualTo("USD");
        assertThat(event.occurredAt()).isEqualTo(OCCURRED_AT);

        CostRecordedEvent same = new CostRecordedEvent(
                EVENT_ID, 10L, 1L, 2L, "claude-sonnet-5-5", "anthropic", "CHAT",
                100L, 50L, 150L, new BigDecimal("0.0123"), "USD", OCCURRED_AT);
        assertThat(event).isEqualTo(same).hasSameHashCodeAs(same);
        assertThat(event).isNotEqualTo(new CostRecordedEvent(
                EVENT_ID, 10L, 1L, 2L, "claude-sonnet-5-5", "anthropic", "CHAT",
                100L, 50L, 150L, new BigDecimal("0.0124"), "USD", OCCURRED_AT));
    }

    @Test
    @DisplayName("ExecutionEventMessage carries execution event payload")
    void executionEventMessageCarriesPayload() {
        ExecutionEventMessage event = new ExecutionEventMessage(
                EVENT_ID, 10L, 5, "STEP_COMPLETED", "{\"step\":5}", OCCURRED_AT, 1L, 2L, "INTERNAL");

        assertThat(event.eventId()).isEqualTo(EVENT_ID);
        assertThat(event.executionId()).isEqualTo(10L);
        assertThat(event.seq()).isEqualTo(5);
        assertThat(event.eventType()).isEqualTo("STEP_COMPLETED");
        assertThat(event.payload()).isEqualTo("{\"step\":5}");
        assertThat(event.occurredAt()).isEqualTo(OCCURRED_AT);
        assertThat(event.tenantId()).isEqualTo(1L);
        assertThat(event.agentId()).isEqualTo(2L);
        assertThat(event.sensitivity()).isEqualTo("INTERNAL");

        ExecutionEventMessage same = new ExecutionEventMessage(
                EVENT_ID, 10L, 5, "STEP_COMPLETED", "{\"step\":5}", OCCURRED_AT, 1L, 2L, "INTERNAL");
        assertThat(event).isEqualTo(same).hasSameHashCodeAs(same);
        assertThat(event).isNotEqualTo(new ExecutionEventMessage(
                EVENT_ID, 10L, 5, "STEP_COMPLETED", "{\"step\":5}", OCCURRED_AT, 1L, 2L, "PUBLIC"));
    }
}
