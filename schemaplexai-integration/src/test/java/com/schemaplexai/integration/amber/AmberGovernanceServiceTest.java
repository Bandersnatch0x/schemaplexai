package com.schemaplexai.integration.amber;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link AmberGovernanceService} 对 amber-protocol 2.1.0 输出与退出码语义的测试。
 *
 * <p>测试数据来自真实 CLI 2.1.0 输出（已脱敏）。
 */
class AmberGovernanceServiceTest {

    @TempDir
    Path tempDir;

    private FakeCliRunner cliRunner;
    private AmberGovernanceService service;
    private Path normalizedRoot;

    @BeforeEach
    void setUp() {
        cliRunner = new FakeCliRunner();
        AmberWorkspaceGuard workspaceGuard = new AmberWorkspaceGuard(tempDir.toString());
        service = new AmberGovernanceService(new ObjectMapper(), workspaceGuard, cliRunner);
        normalizedRoot = tempDir.toAbsolutePath().normalize();
    }

    // ---------- governance report ----------

    @Test
    void generateReport_parsesRealAmberProtocol210JsonOutput() throws Exception {
        cliRunner.respond(0, fixture("amber/governance-report-2.1.0.json"));

        AmberGovernanceReport report = service.generateReport(tempDir);

        assertThat(report.getTarget()).isEqualTo("/workspace/demo");
        assertThat(report.getGeneratedAt()).isNotBlank();
        assertThat(report.getProductValueLoop()).isNotBlank();
        assertThat(report.getDecision()).isEqualTo("warn");

        assertThat(report.getScores()).isNotNull();
        assertThat(report.getScores().getOverall()).isEqualTo(86);
        assertThat(report.getScores().getGovernance()).isEqualTo(68);
        assertThat(report.getScores().getEvidence()).isEqualTo(100);
        assertThat(report.getScores().getContinuity()).isEqualTo(80);
        assertThat(report.getScores().getSafety()).isEqualTo(90);
        assertThat(report.getScores().getMaintenance()).isEqualTo(100);

        assertThat(report.getSummary()).isNotNull();
        assertThat(report.getSummary().getReadinessFindings()).isEqualTo(5);
        assertThat(report.getSummary().getFeatures()).isZero();

        assertThat(report.getReadiness()).isNotNull();
        assertThat(report.getReadiness().getDecision()).isEqualTo("warn");
        assertThat(report.getReadiness().getFindings()).hasSize(5);
        AmberGovernanceFinding firstFinding = report.getReadiness().getFindings().get(0);
        assertThat(firstFinding.getSeverity()).isEqualTo("warning");
        assertThat(firstFinding.getId()).isEqualTo("missing-governance-doc");
        assertThat(firstFinding.getMessage()).contains("POLICY.md");
        assertThat(firstFinding.getFile()).isEqualTo(".amber/governance/POLICY.md");
        assertThat(report.getReadiness().getSections()).containsKeys("policy", "docs", "evidence");

        assertThat(report.getNextActions()).hasSize(4);
        AmberNextAction firstAction = report.getNextActions().get(0);
        assertThat(firstAction.getId()).isEqualTo("lifecycle-verify");
        assertThat(firstAction.getSeverity()).isEqualTo("medium");
        assertThat(firstAction.getWhy()).isNotBlank();
        assertThat(firstAction.getCommand()).contains("session verify");
        assertThat(firstAction.getExpectedOutcome()).isNotBlank();
        assertThat(firstAction.getBlocks()).containsExactly("product-loop", "next-command");
        assertThat(firstAction.getFinding()).isEqualTo("Record session verification");

        assertThat(report.getErrors()).isEmpty();
        assertThat(report.getWarnings()).hasSize(5);
        assertThat(report.getMaintenance()).containsKey("wikiLint");
        assertThat(report.getWorkflowEffectiveness()).containsKey("noProgress");
        assertThat(report.getMemoryChannelMix()).isNull();
        assertThat(report.getAttemptMetrics()).containsKey("attempts_requested_total");
        assertThat(report.getText()).startsWith("Amber Governance Report:");

        assertThat(cliRunner.lastArgs).containsExactly(
                "governance", "report", "--target", normalizedRoot.toString(), "--json");
        assertThat(cliRunner.lastTimeoutSeconds).isEqualTo(60L);
    }

    @Test
    void generateReport_ignoresUnknownFieldsFromNewerCliVersions() throws Exception {
        cliRunner.respond(0, """
                {
                  "target": "/workspace/demo",
                  "decision": "ready",
                  "scores": {"overall": 95, "futureScore": 1},
                  "readiness": {"decision": "ready", "findings": [], "futureSection": {}},
                  "nextActions": [{"id": "none", "futureField": true}],
                  "futureTopLevel": {"x": 1},
                  "errors": [],
                  "warnings": []
                }
                """);

        AmberGovernanceReport report = service.generateReport(tempDir);

        assertThat(report.getDecision()).isEqualTo("ready");
        assertThat(report.getScores().getOverall()).isEqualTo(95);
        assertThat(report.getNextActions()).hasSize(1);
        assertThat(report.getNextActions().get(0).getId()).isEqualTo("none");
    }

    @Test
    void generateReport_acceptsStructuredReportWithFindingsExitCode() throws Exception {
        cliRunner.respond(1, fixture("amber/governance-report-2.1.0.json"));

        AmberGovernanceReport report = service.generateReport(tempDir);

        assertThat(report.getDecision()).isEqualTo("warn");
        assertThat(report.getScores().getOverall()).isEqualTo(86);
    }

    @Test
    void generateReport_failsWhenCliExitsNonZeroWithoutReportJson() {
        cliRunner.respond(1, "Error: cannot read governance files");

        IOException error = assertThrows(IOException.class, () -> service.generateReport(tempDir));

        assertThat(error.getMessage()).contains("exited with code 1").contains("cannot read governance files");
    }

    @Test
    void generateReport_failsWhenCliExitsZeroWithInvalidJson() {
        cliRunner.respond(0, "not a json report");

        IOException error = assertThrows(IOException.class, () -> service.generateReport(tempDir));

        assertThat(error.getMessage()).contains("Failed to parse Amber governance report JSON");
    }

    @Test
    void generateReport_failsWhenJsonIsNotAGovernanceReport() {
        cliRunner.respond(0, "{\"target\":\"/workspace/demo\",\"errors\":[\"boom\"],\"warnings\":[]}");

        IOException error = assertThrows(IOException.class, () -> service.generateReport(tempDir));

        assertThat(error.getMessage()).contains("Unexpected Amber governance report output");
    }

    @Test
    void generateReport_treatsExitCodeAboveOneAsCliFailure() {
        cliRunner.respond(2, fixtureQuietly("amber/governance-report-2.1.0.json"));

        IOException error = assertThrows(IOException.class, () -> service.generateReport(tempDir));

        assertThat(error.getMessage()).contains("exited with code 2");
    }

    // ---------- handoff bundle ----------

    @Test
    void generateHandoffBundle_writtenPrefixWithExitOneReturnsPathAndWarnings() throws Exception {
        cliRunner.respond(1, workspaceFixture("amber/handoff-bundle-written-2.1.0.txt"));

        AmberHandoffBundleResult result = service.generateHandoffBundle(tempDir);

        Path expectedBundlePath = normalizedRoot.resolve(".amber/handoff/latest");
        assertThat(Path.of(result.getBundlePath())).isEqualTo(expectedBundlePath);
        assertThat(result.getWarnings()).containsExactly("session-handoff.md is missing.");
        assertThat(cliRunner.lastArgs).containsExactly(
                "handoff", "bundle", "--target", normalizedRoot.toString());
        assertThat(cliRunner.lastTimeoutSeconds).isEqualTo(60L);
    }

    @Test
    void generateHandoffBundle_createdPrefixWithExitZeroReturnsPathWithoutWarnings() throws Exception {
        cliRunner.respond(0, workspaceFixture("amber/handoff-bundle-created-legacy.txt"));

        AmberHandoffBundleResult result = service.generateHandoffBundle(tempDir);

        assertThat(Path.of(result.getBundlePath()))
                .isEqualTo(normalizedRoot.resolve(".amber/handoff/latest"));
        assertThat(result.getWarnings()).isEmpty();
    }

    @Test
    void generateHandoffBundle_stripsAnsiAndCollectsErrorsAndWarningsSections() throws Exception {
        String output = "\u001B[32mHandoff bundle written: " + normalizedRoot
                + "/.amber/handoff/latest\u001B[0m\r\n"
                + "Files: 7\r\n"
                + "Errors: 2\r\n"
                + "  - session-handoff.md is missing.\r\n"
                + "  - PROGRESS.md next action is missing.\r\n"
                + "Warnings: 1\r\n"
                + "  - wiki link is stale.\r\n";
        cliRunner.respond(1, output);

        AmberHandoffBundleResult result = service.generateHandoffBundle(tempDir);

        assertThat(Path.of(result.getBundlePath()))
                .isEqualTo(normalizedRoot.resolve(".amber/handoff/latest"));
        assertThat(result.getWarnings()).containsExactly(
                "session-handoff.md is missing.",
                "PROGRESS.md next action is missing.",
                "wiki link is stale.");
    }

    @Test
    void generateHandoffBundle_exitOneWithBundleWrittenButNoErrorLinesAddsGenericWarning() throws Exception {
        String output = "Handoff bundle written: " + normalizedRoot + "/.amber/handoff/latest\n";
        cliRunner.respond(1, output);

        AmberHandoffBundleResult result = service.generateHandoffBundle(tempDir);

        assertThat(result.getWarnings()).containsExactly(
                "Amber CLI exited with code 1 after writing the handoff bundle");
    }

    @Test
    void generateHandoffBundle_failsWhenExitOneWithoutBundlePath() {
        cliRunner.respond(1, "Error: target is not readable");

        IOException error = assertThrows(IOException.class, () -> service.generateHandoffBundle(tempDir));

        assertThat(error.getMessage()).contains("exited with code 1").contains("target is not readable");
    }

    @Test
    void generateHandoffBundle_failsWhenExitZeroWithoutBundlePath() {
        cliRunner.respond(0, "unexpected output");

        IOException error = assertThrows(IOException.class, () -> service.generateHandoffBundle(tempDir));

        assertThat(error.getMessage()).contains("Failed to parse bundle path from output");
    }

    @Test
    void generateHandoffBundle_treatsExitCodeAboveOneAsCliFailure() {
        String output = "Handoff bundle written: " + normalizedRoot + "/.amber/handoff/latest\n";
        cliRunner.respond(2, output);

        IOException error = assertThrows(IOException.class, () -> service.generateHandoffBundle(tempDir));

        assertThat(error.getMessage()).contains("exited with code 2");
    }

    @Test
    void generateHandoffBundle_rejectsBundlePathOutsideWorkspaceRoot() {
        cliRunner.respond(0, "Handoff bundle written: /outside/latest\n");

        assertThrows(IllegalArgumentException.class, () -> service.generateHandoffBundle(tempDir));
    }

    // ---------- doctor ----------

    @Test
    void runDoctor_exitOneWithStructuredOutputReturnsChecksAndFailures() throws Exception {
        cliRunner.respond(1, fixture("amber/doctor-2.1.0.json"));

        AmberDoctorResult doctor = service.runDoctor(tempDir);

        assertThat(doctor.getTarget()).isEqualTo("/workspace/demo");
        assertThat(doctor.getClassification()).containsEntry("type", "unharnessed-target-repo");
        assertThat(doctor.getChecks()).hasSize(10);
        assertThat(doctor.getChecks().stream().filter(check -> Boolean.FALSE.equals(check.getPassed()))).hasSize(7);
        assertThat(doctor.getChecks().stream().filter(check -> check.getPassed() == null)).hasSize(2);
        assertThat(doctor.getChecks().stream().filter(check -> Boolean.TRUE.equals(check.getPassed()))).hasSize(1);

        AmberDoctorCheck firstCheck = doctor.getChecks().get(0);
        assertThat(firstCheck.getName()).isEqualTo("Required harness files");
        assertThat(firstCheck.getPassed()).isFalse();
        assertThat(firstCheck.getDetail()).isEqualTo("20 missing");
        assertThat(firstCheck.getRemedy()).isEqualTo("amber init --target /workspace/demo");

        assertThat(doctor.getErrors()).hasSize(26);
        assertThat(doctor.getErrors()).contains("Missing required file: AGENTS.md");
        assertThat(doctor.getWarnings()).isEmpty();

        assertThat(cliRunner.lastArgs).containsExactly(
                "doctor", "--target", normalizedRoot.toString(), "--json");
        assertThat(cliRunner.lastTimeoutSeconds).isEqualTo(30L);
    }

    @Test
    void runDoctor_exitZeroWithStructuredOutputReturnsResult() throws Exception {
        cliRunner.respond(0, fixture("amber/doctor-2.1.0.json"));

        AmberDoctorResult doctor = service.runDoctor(tempDir);

        assertThat(doctor.getChecks()).hasSize(10);
        assertThat(doctor.getErrors()).hasSize(26);
    }

    @Test
    void runDoctor_failsWhenProcessCrashesWithNonJsonOutput() {
        cliRunner.respond(1, "node:internal/modules/cjs/loader: Cannot find module 'scripts/amber.js'");

        IOException error = assertThrows(IOException.class, () -> service.runDoctor(tempDir));

        assertThat(error.getMessage()).contains("exited with code 1").contains("Cannot find module");
    }

    @Test
    void runDoctor_failsWhenOutputIsEmpty() {
        cliRunner.respond(1, "");

        IOException error = assertThrows(IOException.class, () -> service.runDoctor(tempDir));

        assertThat(error.getMessage()).contains("produced no output");
    }

    @Test
    void runDoctor_failsWhenExitZeroOutputIsNotDoctorJson() {
        cliRunner.respond(0, "not json");

        IOException error = assertThrows(IOException.class, () -> service.runDoctor(tempDir));

        assertThat(error.getMessage()).contains("Failed to parse Amber doctor JSON");
    }

    @Test
    void runDoctor_failsWhenJsonHasNoChecks() {
        cliRunner.respond(1, "{\"target\":\"/workspace/demo\",\"errors\":[\"boom\"],\"warnings\":[]}");

        IOException error = assertThrows(IOException.class, () -> service.runDoctor(tempDir));

        assertThat(error.getMessage()).contains("exited with code 1");
    }

    @Test
    void runDoctor_treatsExitCodeAboveOneAsCliFailure() throws Exception {
        cliRunner.respond(2, fixture("amber/doctor-2.1.0.json"));

        IOException error = assertThrows(IOException.class, () -> service.runDoctor(tempDir));

        assertThat(error.getMessage()).contains("exited with code 2");
    }

    @Test
    void runDoctor_propagatesRunnerFailure() {
        cliRunner.fail(new IOException("Amber CLI timed out after 30s"));

        IOException error = assertThrows(IOException.class, () -> service.runDoctor(tempDir));

        assertThat(error.getMessage()).contains("timed out");
    }

    // ---------- audit ----------

    @Test
    void runAudit_returnsCliOutputOnSuccess() throws Exception {
        String output = workspaceFixture("amber/audit-summary-2.1.0.txt");
        cliRunner.respond(0, output);

        String result = service.runAudit(tempDir);

        assertThat(result).isEqualTo(output);
        assertThat(cliRunner.lastArgs).containsExactly(
                "audit", "--target", normalizedRoot.toString(), "--summary");
        assertThat(cliRunner.lastTimeoutSeconds).isEqualTo(30L);
    }

    @Test
    void runAudit_failsOnNonZeroExitCode() {
        cliRunner.respond(1, "Error: audit failed");

        IOException error = assertThrows(IOException.class, () -> service.runAudit(tempDir));

        assertThat(error.getMessage()).contains("exited with code 1").contains("audit failed");
    }

    // ---------- helpers ----------

    private String workspaceFixture(String resource) throws IOException {
        return fixture(resource).replace("{{WORKSPACE}}", normalizedRoot.toString());
    }

    private static String fixture(String resource) throws IOException {
        try (InputStream input = AmberGovernanceServiceTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertThat(input).as("fixture %s should exist", resource).isNotNull();
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String fixtureQuietly(String resource) {
        try {
            return fixture(resource);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class FakeCliRunner implements AmberCliRunner {

        private int exitCode;
        private String output = "";
        private IOException failure;
        private List<String> lastArgs;
        private long lastTimeoutSeconds;

        void respond(int exitCode, String output) {
            this.exitCode = exitCode;
            this.output = output;
            this.failure = null;
        }

        void fail(IOException failure) {
            this.failure = failure;
        }

        @Override
        public CliResult run(long timeoutSeconds, String... args) throws IOException, InterruptedException {
            this.lastTimeoutSeconds = timeoutSeconds;
            this.lastArgs = List.of(args);
            if (failure != null) {
                throw failure;
            }
            return new CliResult(exitCode, output);
        }
    }
}
