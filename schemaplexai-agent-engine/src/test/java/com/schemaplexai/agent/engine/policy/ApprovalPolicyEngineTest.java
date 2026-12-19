package com.schemaplexai.agent.engine.policy;

import com.schemaplexai.agent.engine.approval.ToolRiskClassifier;
import com.schemaplexai.agent.engine.tool.ToolCall;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ApprovalPolicyEngineTest {

    private LocalPolicyCache cache;
    private ApprovalPolicyEngine engine;

    @BeforeEach
    void setUp() {
        cache = new LocalPolicyCache();
        engine = new ApprovalPolicyEngine(cache, new ToolRiskClassifier());
    }

    @Test
    void shouldDecideFromRiskClassifierForToolCall() {
        assertThat(engine.decide(new ToolCall("systemShutdown"), 1L))
                .isEqualTo(ApprovalPolicyDecision.BPMN_APPROVAL);
        assertThat(engine.decide(new ToolCall("volumeDelete"), 1L))
                .isEqualTo(ApprovalPolicyDecision.FAST_APPROVAL);
        assertThat(engine.decide(new ToolCall("fileRead"), 1L))
                .isEqualTo(ApprovalPolicyDecision.AUTO_APPROVE);
    }

    @Test
    void shouldAlwaysRequireBpmnForCriticalRisk() {
        cache.put(7L, "approval", "{\"mediumRiskApproval\":\"auto\"}");

        assertThat(engine.decideFromRisk("CRITICAL", 7L))
                .isEqualTo(ApprovalPolicyDecision.BPMN_APPROVAL);
    }

    @Test
    void shouldUseFastApprovalForHighRiskByDefault() {
        assertThat(engine.decideFromRisk("HIGH", 7L))
                .isEqualTo(ApprovalPolicyDecision.FAST_APPROVAL);
        assertThat(engine.decideFromRisk("HIGH", null))
                .isEqualTo(ApprovalPolicyDecision.FAST_APPROVAL);
    }

    @Test
    void shouldEscalateHighRiskWhenTenantPolicyRequiresBpmn() {
        cache.put(7L, "approval", "{\"highRiskApproval\":\"bpmn\"}");
        assertThat(engine.decideFromRisk("HIGH", 7L))
                .isEqualTo(ApprovalPolicyDecision.BPMN_APPROVAL);

        cache.put(8L, "approval", "{\"highRiskApproval\": \"bpmn\"}");
        assertThat(engine.decideFromRisk("HIGH", 8L))
                .isEqualTo(ApprovalPolicyDecision.BPMN_APPROVAL);
    }

    @Test
    void shouldHonorTenantMediumRiskPolicy() {
        cache.put(7L, "approval", "{\"mediumRiskApproval\":\"auto\"}");
        assertThat(engine.decideFromRisk("MEDIUM", 7L))
                .isEqualTo(ApprovalPolicyDecision.AUTO_APPROVE);

        cache.put(8L, "approval", "{\"mediumRiskApproval\": \"bpmn\"}");
        assertThat(engine.decideFromRisk("MEDIUM", 8L))
                .isEqualTo(ApprovalPolicyDecision.BPMN_APPROVAL);

        cache.put(9L, "approval", "{\"mediumRiskApproval\":\"fast\"}");
        assertThat(engine.decideFromRisk("MEDIUM", 9L))
                .isEqualTo(ApprovalPolicyDecision.FAST_APPROVAL);
    }

    @Test
    void shouldFallBackToFastApprovalForMediumRiskWithoutMatchingPolicy() {
        assertThat(engine.decideFromRisk("MEDIUM", 7L))
                .isEqualTo(ApprovalPolicyDecision.FAST_APPROVAL);

        cache.put(7L, "approval", "{\"mediumRiskApproval\":\"unknown\"}");
        assertThat(engine.decideFromRisk("MEDIUM", 7L))
                .isEqualTo(ApprovalPolicyDecision.FAST_APPROVAL);
    }

    @Test
    void shouldAutoApproveLowRisk() {
        assertThat(engine.decideFromRisk("LOW", 7L))
                .isEqualTo(ApprovalPolicyDecision.AUTO_APPROVE);
    }

    @Test
    void shouldFailClosedWhenCoreUnreachable() {
        assertThat(engine.decideWithFallback(new ToolCall("fileRead"), 7L, false))
                .isEqualTo(ApprovalPolicyDecision.FAST_APPROVAL);
        assertThat(engine.decideWithFallback(new ToolCall("fileRead"), 7L, true))
                .isEqualTo(ApprovalPolicyDecision.AUTO_APPROVE);
        assertThat(engine.decideWithFallback(new ToolCall("systemShutdown"), 7L, true))
                .isEqualTo(ApprovalPolicyDecision.BPMN_APPROVAL);
    }
}
