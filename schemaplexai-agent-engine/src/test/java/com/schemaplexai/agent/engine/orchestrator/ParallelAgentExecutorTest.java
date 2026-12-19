package com.schemaplexai.agent.engine.orchestrator;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class ParallelAgentExecutorTest {

    private final AgentRouter router = new AgentRouter();
    private final List<AgentRouter.AgentCapability> agents = List.of(
            new AgentRouter.AgentCapability("coder-1", "Writes code", Set.of("code", "java"), 2),
            new AgentRouter.AgentCapability("tester-1", "Writes tests", Set.of("test", "unit"), 2)
    );

    @Test
    void shouldExecuteAllSubTasksAndPreserveOrder() {
        ParallelAgentExecutor executor = new ParallelAgentExecutor(router, Runnable::run);
        CoordinatorAgent.CoordinationRequest request = new CoordinatorAgent.CoordinationRequest(
                1L, "tenant-1",
                List.of("Write java code", "Write unit tests"),
                CoordinatorAgent.CoordinationStrategy.PARALLEL);

        List<SubTaskResult> results = executor.execute(request, agents);

        assertThat(results).hasSize(2);
        assertThat(results.get(0).taskDescription()).isEqualTo("Write java code");
        assertThat(results.get(0).agentId()).isEqualTo("coder-1");
        assertThat(results.get(0).status()).isEqualTo(SubTaskStatus.COMPLETED);
        assertThat(results.get(0).isSuccess()).isTrue();
        assertThat(results.get(1).agentId()).isEqualTo("tester-1");
        assertThat(results.get(1).status()).isEqualTo(SubTaskStatus.COMPLETED);
    }

    @Test
    void shouldReportFailureWhenNoAgentsAvailable() {
        ParallelAgentExecutor executor = new ParallelAgentExecutor(router, Runnable::run);
        CoordinatorAgent.CoordinationRequest request = new CoordinatorAgent.CoordinationRequest(
                1L, "tenant-1", List.of("Write code"), CoordinatorAgent.CoordinationStrategy.PARALLEL);

        List<SubTaskResult> results = executor.execute(request, List.of());

        assertThat(results).hasSize(1);
        assertThat(results.get(0).status()).isEqualTo(SubTaskStatus.FAILED);
        assertThat(results.get(0).agentId()).isNull();
        assertThat(results.get(0).errorMessage()).isEqualTo("No matching agent found");
    }

    @Test
    void shouldCaptureUnexpectedExceptionAsFailedResult() {
        AtomicBoolean called = new AtomicBoolean();
        AgentRouter failingRouter = new AgentRouter() {
            @Override
            public java.util.Optional<AgentCapability> route(String taskDescription,
                                                             List<AgentCapability> availableAgents) {
                called.set(true);
                throw new IllegalStateException("router exploded");
            }
        };
        ParallelAgentExecutor executor = new ParallelAgentExecutor(failingRouter, Runnable::run);
        CoordinatorAgent.CoordinationRequest request = new CoordinatorAgent.CoordinationRequest(
                1L, "tenant-1", List.of("Write code"), CoordinatorAgent.CoordinationStrategy.PARALLEL);

        List<SubTaskResult> results = executor.execute(request, agents);

        assertThat(called).isTrue();
        assertThat(results).hasSize(1);
        assertThat(results.get(0).status()).isEqualTo(SubTaskStatus.FAILED);
        assertThat(results.get(0).errorMessage()).isEqualTo("router exploded");
    }
}
