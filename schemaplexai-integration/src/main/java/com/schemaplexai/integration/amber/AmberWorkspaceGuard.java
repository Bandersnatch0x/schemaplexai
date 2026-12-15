package com.schemaplexai.integration.amber;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Amber 工作空间目录边界
 *
 * <p>所有 Amber 导出与 CLI 调用只允许落在 {@code amber.workspace-root}
 * （默认 {@code ${user.dir}/.amber-workspaces}）之内。调用方传入的路径先规范化，
 * 再校验是否仍在允许根内，拒绝 {@code ..} 逃逸与根外绝对路径。
 */
@Slf4j
@Component
public class AmberWorkspaceGuard {

    private static final String SESSION_DIR_PREFIX = "schemaplex-";
    private static final String SESSIONS_SEGMENT = "sessions";
    private static final String AMBER_SEGMENT = ".amber";
    private static final String UNSAFE_FILENAME_CHARS = "[^A-Za-z0-9._-]";

    private final Path root;

    public AmberWorkspaceGuard(
            @Value("${amber.workspace-root:${user.dir}/.amber-workspaces}") String workspaceRoot) {
        this.root = Path.of(workspaceRoot).toAbsolutePath().normalize();
        log.info("Amber workspace root: {}", root);
    }

    public Path root() {
        return root;
    }

    /**
     * 解析调用方传入的工作空间路径。
     *
     * @param requested 相对路径（基于允许根解析）或绝对路径（必须位于允许根内），
     *                  空值表示允许根本身
     * @return 规范化后的允许根内路径
     * @throws IllegalArgumentException 路径越界或非法
     */
    public Path resolveWorkspace(String requested) {
        if (requested == null || requested.isBlank()) {
            return root;
        }
        Path candidate;
        try {
            candidate = Path.of(requested);
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException("Invalid workspace path: " + requested, e);
        }
        Path resolved = (candidate.isAbsolute() ? candidate : root.resolve(candidate))
                .toAbsolutePath()
                .normalize();
        return assertWithinRoot(resolved);
    }

    /**
     * 校验已解析的路径位于允许根内。
     *
     * <p>先做词法规范化与根前缀校验，再拒绝路径中的任何符号链接分量，
     * 最后对已存在的路径段取真实路径（跟随链接）确认仍位于允许根内。
     */
    public Path assertWithinRoot(Path path) {
        if (path == null) {
            throw new IllegalArgumentException("Workspace path must not be null");
        }
        Path normalized = path.toAbsolutePath().normalize();
        if (!normalized.startsWith(root)) {
            throw new IllegalArgumentException("Path escapes Amber workspace root: " + path);
        }
        rejectSymlinkComponents(normalized);
        verifyRealPathContained(normalized, path);
        return normalized;
    }

    private void rejectSymlinkComponents(Path normalized) {
        Path current = root;
        for (Path name : root.relativize(normalized)) {
            current = current.resolve(name);
            if (Files.isSymbolicLink(current)) {
                throw new IllegalArgumentException("Symbolic link not allowed in Amber workspace path: " + normalized);
            }
        }
    }

    private void verifyRealPathContained(Path normalized, Path original) {
        Path existing = normalized;
        while (existing != null && !Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) {
            existing = existing.getParent();
        }
        if (existing == null) {
            return;
        }
        try {
            Path realPath = existing.toRealPath();
            if (!realPath.startsWith(realRoot())) {
                throw new IllegalArgumentException("Path escapes Amber workspace root: " + original);
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("Invalid workspace path: " + original, e);
        }
    }

    private Path realRoot() throws IOException {
        Path existing = root;
        List<Path> missing = new ArrayList<>();
        while (existing != null && !Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) {
            Path name = existing.getFileName();
            if (name == null) {
                break;
            }
            missing.add(name);
            existing = existing.getParent();
        }
        Path base = existing == null ? root : existing.toRealPath();
        for (int i = missing.size() - 1; i >= 0; i--) {
            base = base.resolve(missing.get(i));
        }
        return base;
    }

    /**
     * 生成并校验会话输出目录。
     *
     * <p>目录名只由清理后的 conversationId（或 executionId）拼装，调用方无法注入
     * 路径分隔符或 {@code ..}，生成后再校验仍位于允许根内。
     */
    public Path resolveSessionDir(Path workspace, Long executionId, String conversationId) {
        if (executionId == null) {
            throw new IllegalArgumentException("Execution id must not be null");
        }
        Path workspaceRoot = assertWithinRoot(workspace);
        String rawName = (conversationId == null || conversationId.isBlank())
                ? String.valueOf(executionId)
                : conversationId;
        String safeName = rawName.replaceAll(UNSAFE_FILENAME_CHARS, "-");
        Path sessionDir = workspaceRoot.resolve(AMBER_SEGMENT)
                .resolve(SESSIONS_SEGMENT)
                .resolve(SESSION_DIR_PREFIX + safeName)
                .normalize();
        return assertWithinRoot(sessionDir);
    }
}