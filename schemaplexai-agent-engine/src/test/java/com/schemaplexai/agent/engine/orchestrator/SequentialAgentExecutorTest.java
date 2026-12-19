package com.schemaplexai.agent.engine.orchestrator;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class SequentialAgentExecutorTest {

    @Test
    void shouldExecuteSubTasksInOrderWithAccumulatedContext() {
        List<String> routedTasks = new ArrayList<>();
        AgentRouter router = new AgentRouter() {
            @Override
            public Optional<AgentCapability> route(String taskDescription, List<AgentCapability> availableAgents) {
                routedTasks.add(taskDescription);
                return super.route(taskDescription, availableAgents);
            }
        };
        List<AgentRouter.AgentCapability> agents = List.of(
                new AgentRouter.AgentCapability("coder-1", "Writes code", Set.of("java"), 2),
                new AgentRouter.AgentCapability("tester-1", "Writes tests", Set.of("beta", "unit"), 2)
        );
        SequentialAgentExecutor executor = new SequentialAgentExecutor(router);
        CoordinatorAgent.CoordinationRequest request = new CoordinatorAgent.CoordinationRequest(
                1L, "tenant-1",
                List.of("alpha java", "beta unit"),
                CoordinatorAgent.CoordinationStrategy.SEQUENTIAL);

        List<SubTaskResult> results = executor.execute(request, agents);

        assertThat(results).hasSize(2);
        assertThat(results.get(0).agentId()).isEqualTo("coder-1");
        assertThat(results.get(0).status()).isEqualTo(SubTaskStatus.COMPLETED);
        assertThat(results.get(1).agentId()).isEqualTo("tester-1");
        assertThat(results.get(1).status()).isEqualTo(SubTaskStatus.COMPLETED);
        assertThat(routedTasks).hasSize(2);
        assertThat(routedTasks.get(1)).contains("Previous results:").contains("[coder-1] alpha java");
    }

    @Test
    void shouldStopWhenNoAgentMatchesSubTask() {
        SequentialAgentExecutor executor = new SequentialAgentExecutor(new AgentRouter());
        CoordinatorAgent.CoordinationRequest request = new CoordinatorAgent.CoordinationRequest(
                1L, "tenant-1",
                List.of("First task", "Second task"),
                CoordinatorAgent.CoordinationStrategy.SEQUENTIAL);

        List<SubTaskResult> results = executor.execute(request, List.of());

        assertThat(results).hasSize(1);
        assertThat(results.get(0).status()).isEqualTo(SubTaskStatus.FAILED);
        assertThat(results.get(0).errorMessage()).isEqualTo("No matching agent found");
    }
}
