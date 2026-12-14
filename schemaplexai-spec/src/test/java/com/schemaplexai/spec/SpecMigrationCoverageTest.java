package com.schemaplexai.spec;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Keeps tables added by the spec-governance work covered by an upgrade
 * migration (review BL-1): a fresh init that creates a table is not enough if
 * an existing database never gets it.
 * <p>
 * Limitations: this is a textual check, not SQL execution. The
 * {@link #ADDED_TABLES} list is maintained by hand and must be extended when a
 * new table lands; it also cannot prove that a migration runs successfully.
 */
class SpecMigrationCoverageTest {

    /** Tables introduced by the spec-governance work; extend on new tables. */
    private static final Set<String> ADDED_TABLES = Set.of("sf_spec_change");

    private static final Pattern CREATE_TABLE = Pattern.compile(
            "create\\s+table\\s+(?:if\\s+not\\s+exists\\s+)?([a-z0-9_]+)");

    @Test
    void everyAddedTable_isCreatedByInitAndByAnUpgradeMigration() throws IOException {
        Set<String> initTables = tablesCreatedBy(
                normalized(readRepoFile("docker/postgres/init/01-init-schema.sql")));

        Set<String> migrationTables = new LinkedHashSet<>();
        try (Stream<Path> files = Files.list(repoPath("docker/postgres/migrations"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".sql")).toList()) {
                migrationTables.addAll(tablesCreatedBy(normalized(Files.readString(file))));
            }
        }

        for (String table : ADDED_TABLES) {
            assertThat(initTables)
                    .as("%s must exist in the fresh init schema", table)
                    .contains(table);
            assertThat(migrationTables)
                    .as("%s must be created by an idempotent upgrade migration", table)
                    .contains(table);
        }

        // A migration may not create a table that a fresh init does not have.
        assertThat(migrationTables)
                .as("migration-created tables must match the init schema")
                .isSubsetOf(initTables);
    }

    private static Set<String> tablesCreatedBy(String sql) {
        Set<String> tables = new LinkedHashSet<>();
        Matcher matcher = CREATE_TABLE.matcher(sql);
        while (matcher.find()) {
            tables.add(matcher.group(1).toLowerCase(Locale.ROOT));
        }
        return tables;
    }

    private static String normalized(String sql) {
        return sql.replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static String readRepoFile(String relativePath) throws IOException {
        return Files.readString(repoPath(relativePath));
    }

    private static Path repoPath(String relativePath) {
        Path dir = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        for (int depth = 0; depth < 5 && dir != null; depth++, dir = dir.getParent()) {
            Path candidate = dir.resolve(relativePath);
            if (Files.exists(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException(
                "Cannot locate " + relativePath + " above " + System.getProperty("user.dir"));
    }
}