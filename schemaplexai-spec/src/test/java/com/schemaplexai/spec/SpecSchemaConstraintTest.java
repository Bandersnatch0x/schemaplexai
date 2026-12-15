package com.schemaplexai.spec;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Keeps the fresh-init schema and the G3 ops migration in sync on the
 * {@code UNIQUE(spec_id, version)} guard (review finding M2). The migration
 * itself needs PostgreSQL to execute, so this pins the textual contract, and
 * checks that the migration lists duplicates instead of deleting them.
 */
class SpecSchemaConstraintTest {

    private static final String UNIQUE_SPEC_VERSION =
            "constraint uk_spec_version_spec_version unique (spec_id, version)";

    @Test
    void initSchemaAndMigration_declareTheSameVersionUniqueness() throws IOException {
        String init = normalized(readRepoFile("docker/postgres/init/01-init-schema.sql"));
        String migration = normalized(readRepoFile("docker/postgres/migrations/20261214_spec_governance_g3.sql"));

        assertThat(init).contains(UNIQUE_SPEC_VERSION);
        assertThat(migration).contains(UNIQUE_SPEC_VERSION);
        assertThat(migration)
                .as("duplicate rows are reported for manual handling, not deleted")
                .contains("having count(*) > 1")
                .doesNotContain("delete from sf_spec_version");
    }

    private static String normalized(String sql) {
        return sql.replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static String readRepoFile(String relativePath) throws IOException {
        Path dir = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        for (int depth = 0; depth < 5 && dir != null; depth++, dir = dir.getParent()) {
            Path candidate = dir.resolve(relativePath);
            if (Files.isRegularFile(candidate)) {
                return Files.readString(candidate);
            }
        }
        throw new IllegalStateException(
                "Cannot locate " + relativePath + " above " + System.getProperty("user.dir"));
    }
}