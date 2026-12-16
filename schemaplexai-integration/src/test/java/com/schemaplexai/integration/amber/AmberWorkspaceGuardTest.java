package com.schemaplexai.integration.amber;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link AmberWorkspaceGuard} 单元测试：工作空间与会话目录边界
 */
class AmberWorkspaceGuardTest {

    private AmberWorkspaceGuard guard;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        guard = new AmberWorkspaceGuard(tempDir.toString());
    }

    @Test
    void resolveWorkspace_shouldReturnRootForBlankInput() {
        assertThat(guard.resolveWorkspace(null)).isEqualTo(tempDir.toAbsolutePath().normalize());
        assertThat(guard.resolveWorkspace("  ")).isEqualTo(tempDir.toAbsolutePath().normalize());
    }

    @Test
    void resolveWorkspace_shouldResolveRelativePathUnderRoot() {
        Path resolved = guard.resolveWorkspace("project-a");

        assertThat(resolved).isEqualTo(tempDir.toAbsolutePath().normalize().resolve("project-a"));
    }

    @Test
    void resolveWorkspace_shouldAcceptAbsolutePathInsideRoot() {
        Path inside = tempDir.toAbsolutePath().normalize().resolve("nested");

        assertThat(guard.resolveWorkspace(inside.toString())).isEqualTo(inside);
    }

    @Test
    void resolveWorkspace_shouldRejectParentTraversal() {
        assertThrows(IllegalArgumentException.class, () -> guard.resolveWorkspace(".."));
        assertThrows(IllegalArgumentException.class, () -> guard.resolveWorkspace("project/../../escape"));
    }

    @Test
    void resolveWorkspace_shouldRejectAbsolutePathOutsideRoot() {
        Path outside = tempDir.toAbsolutePath().normalize().getParent();

        assertThrows(IllegalArgumentException.class, () -> guard.resolveWorkspace(outside.toString()));
    }

    @Test
    void assertWithinRoot_shouldRejectNullPath() {
        assertThrows(IllegalArgumentException.class, () -> guard.assertWithinRoot(null));
    }

    @Test
    void resolveSessionDir_shouldSanitizeConversationId() {
        Path sessionDir = guard.resolveSessionDir(tempDir, 7L, "../../etc/passwd");

        assertThat(sessionDir.startsWith(tempDir.toAbsolutePath().normalize())).isTrue();
        assertThat(sessionDir.getFileName().toString()).isEqualTo("schemaplex-..-..-etc-passwd");
        assertThat(sessionDir.getParent().getFileName().toString()).isEqualTo("sessions");
        assertThat(sessionDir.getParent().getParent().getFileName().toString()).isEqualTo(".amber");
    }

    @Test
    void resolveSessionDir_shouldFallBackToExecutionId() {
        Path sessionDir = guard.resolveSessionDir(tempDir, 9L, "  ");

        assertThat(sessionDir.getFileName().toString()).isEqualTo("schemaplex-9");
    }

    @Test
    void resolveSessionDir_shouldRejectWorkspaceOutsideRoot() {
        Path outside = tempDir.toAbsolutePath().normalize().getParent();

        assertThrows(IllegalArgumentException.class, () -> guard.resolveSessionDir(outside, 1L, "conv-1"));
    }

    @Test
    void workspaceRootNotYetCreated_isAccepted() {
        Path missingRoot = tempDir.resolve("not-created-yet");
        AmberWorkspaceGuard missingGuard = new AmberWorkspaceGuard(missingRoot.toString());

        Path resolved = missingGuard.resolveWorkspace(null);
        assertThat(resolved).isEqualTo(missingRoot.toAbsolutePath().normalize());
        assertThat(missingGuard.resolveSessionDir(resolved, 5L, "conv-5"))
                .isEqualTo(missingRoot.toAbsolutePath().normalize()
                        .resolve(".amber").resolve("sessions").resolve("schemaplex-conv-5"));
    }

    @Test
    void resolveWorkspace_shouldRejectSymlinkComponentEscapingRoot() {
        Path link = tempDir.resolve("escape-link");
        try {
            Files.createSymbolicLink(link, tempDir.toAbsolutePath().normalize().getParent());
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            Assumptions.assumeTrue(false, "Symbolic links unavailable in this environment: " + e.getMessage());
        }

        assertThrows(IllegalArgumentException.class, () -> guard.resolveWorkspace(link.toString()));
        assertThrows(IllegalArgumentException.class, () -> guard.resolveWorkspace("escape-link/nested"));
    }
}