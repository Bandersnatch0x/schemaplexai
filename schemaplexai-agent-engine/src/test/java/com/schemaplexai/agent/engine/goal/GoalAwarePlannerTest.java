package com.schemaplexai.agent.engine.goal;

import com.schemaplexai.agent.engine.plan.SubTask;
import com.schemaplexai.agent.engine.plan.SubTaskPlan;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GoalAwarePlannerTest {

    private final GoalAwarePlanner planner = new GoalAwarePlanner();

    private GoalMetadata goalWithMilestones(String... milestones) {
        return GoalMetadata.create("goal-1", "Ship feature", "All tests pass", List.of(milestones));
    }

    @Test
    void shouldReturnNullPlanOrGoalUnchanged() {
        assertThat(planner.alignPlanWithGoal(null, goalWithMilestones("m1"))).isNull();
        SubTaskPlan plan = SubTaskPlan.builder().goal("g").build();
        assertThat(planner.alignPlanWithGoal(plan, null)).isSameAs(plan);
    }

    @Test
    void shouldLeavePlanUnchangedWhenAlreadyAligned() {
        SubTaskPlan plan = SubTaskPlan.builder()
                .goal("g")
                .subTasks(List.of(SubTask.builder().id("goal-check-1-abc").description("check").build()))
                .build();

        assertThat(planner.alignPlanWithGoal(plan, goalWithMilestones("m1"))).isSameAs(plan);
    }

    @Test
    void shouldAppendGoalCheckTasksAndFinalEvaluation() {
        SubTask original = SubTask.builder().id("task-1").description("do work").status(SubTask.STATUS_PENDING).build();
        SubTaskPlan plan = SubTaskPlan.builder()
                .goal("ship")
                .subTasks(new java.util.ArrayList<>(List.of(original)))
                .currentSubTaskId("task-1")
                .build();

        SubTaskPlan aligned = planner.alignPlanWithGoal(plan, goalWithMilestones("design", "implement"));

        assertThat(aligned.getGoal()).isEqualTo("ship");
        assertThat(aligned.getCurrentSubTaskId()).isEqualTo("task-1");
        List<SubTask> tasks = aligned.getSubTasks();
        assertThat(tasks).hasSize(4);
        assertThat(tasks.get(0)).isSameAs(original);

        SubTask check1 = tasks.get(1);
        SubTask check2 = tasks.get(2);
        SubTask evaluation = tasks.get(3);
        assertThat(check1.getId()).startsWith("goal-check-1-");
        assertThat(check1.getDescription()).contains("design");
        assertThat(check1.getDependencies()).containsExactly("task-1");
        assertThat(check2.getId()).startsWith("goal-check-2-");
        assertThat(check2.getDescription()).contains("implement");
        assertThat(check2.getDependencies()).containsExactly(check1.getId());
        assertThat(evaluation.getId()).startsWith("goal-check-eval-");
        assertThat(evaluation.getDescription()).contains("Ship feature");
        assertThat(evaluation.getDependencies()).containsExactly(check2.getId());
    }

    @Test
    void shouldHandlePlanWithNoExistingSubTasks() {
        SubTaskPlan plan = SubTaskPlan.builder().goal("ship").build();

        SubTaskPlan aligned = planner.alignPlanWithGoal(plan, goalWithMilestones("only"));

        assertThat(aligned.getSubTasks()).hasSize(2);
        assertThat(aligned.getSubTasks().get(0).getDependencies()).isEmpty();
        assertThat(aligned.getSubTasks().get(1).getId()).startsWith("goal-check-eval-");
        assertThat(aligned.getSubTasks().get(1).getDependencies())
                .containsExactly(aligned.getSubTasks().get(0).getId());
    }

    @Test
    void shouldContinueWithoutProgressWhenPlanHasRemainingWork() {
        SubTaskPlan plan = SubTaskPlan.builder()
                .subTasks(List.of(SubTask.builder().id("t1").status(SubTask.STATUS_PENDING).build()))
                .build();

        assertThat(planner.shouldContinue(plan, null)).isTrue();
        assertThat(planner.shouldContinue(null, null)).isFalse();
        assertThat(planner.shouldContinue(SubTaskPlan.builder().build(), null)).isFalse();
        SubTaskPlan completed = SubTaskPlan.builder()
                .subTasks(List.of(SubTask.builder().id("t1").status(SubTask.STATUS_COMPLETED).build()))
                .build();
        assertThat(planner.shouldContinue(completed, null)).isFalse();
    }

    @Test
    void shouldStopWhenGoalAchievedOrAllMilestonesAchieved() {
        SubTaskPlan plan = SubTaskPlan.builder()
                .subTasks(List.of(SubTask.builder().id("t1").status(SubTask.STATUS_PENDING).build()))
                .build();

        GoalProgress achieved = new GoalProgress("goal-1", 0.8,
                List.of(MilestoneStatus.pending("m1")), "done", null);
        assertThat(planner.shouldContinue(plan, achieved)).isFalse();

        GoalProgress milestonesDone = new GoalProgress("goal-1", 0.5,
                List.of(MilestoneStatus.achieved("m1", "ok"), MilestoneStatus.achieved("m2", "ok")), "partial", null);
        assertThat(planner.shouldContinue(plan, milestonesDone)).isFalse();
    }

    @Test
    void shouldContinueWhenGoalIncompleteAndPlanRemaining() {
        SubTaskPlan plan = SubTaskPlan.builder()
                .subTasks(List.of(SubTask.builder().id("t1").status(SubTask.STATUS_PENDING).build()))
                .build();
        GoalProgress inProgress = new GoalProgress("goal-1", 0.4,
                List.of(MilestoneStatus.achieved("m1", "ok"), MilestoneStatus.pending("m2")), "in progress", null);

        assertThat(planner.shouldContinue(plan, inProgress)).isTrue();
        assertThat(planner.shouldContinue(null, inProgress)).isFalse();

        SubTaskPlan finished = SubTaskPlan.builder()
                .subTasks(List.of(SubTask.builder().id("t1").status(SubTask.STATUS_COMPLETED).build()))
                .build();
        assertThat(planner.shouldContinue(finished, inProgress)).isFalse();
    }
}
