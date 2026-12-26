package com.example.myself_resume_analyzer.db;

import com.example.myself_resume_analyzer.support.TestServices;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 隔离 MySQL 实例上的 Flyway 迁移验证（只操作临时创建的 zhida_it_flyway_* 数据库）。
 */
@EnabledIfSystemProperty(named = "zhida.integration", matches = "true")
@Testcontainers
class FlywayMigrationTest {

    @Container
    private final MySQLContainer<?> database = TestServices.mysql();

    private Connection connection() throws Exception {
        return DriverManager.getConnection(database.getJdbcUrl(), database.getUsername(), database.getPassword());
    }

    @Test
    void emptyDatabaseUsesBaselineWithoutDemoAndAppliesV2V3V4() throws Exception {
        Flyway flyway = Flyway.configure()
                .dataSource(database.getJdbcUrl(), database.getUsername(), database.getPassword())
                .locations("classpath:db/migration")
                .baselineOnMigrate(false)
                .baselineVersion("1")
                .validateOnMigrate(true)
                .load();
        flyway.migrate();

        try (Connection c = connection()) {
            List<String> versions = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    assertTrue(rs.getBoolean("success"), "migration must succeed: " + rs.getString("version"));
                    versions.add(rs.getString("version") + ":" + rs.getString("description"));
                }
            }
            assertEquals(4, versions.size(), "expected 4 applied migrations: " + versions);
            assertTrue(versions.stream().anyMatch(v -> v.startsWith("1:schema without demo")), "B1 baseline must be used: " + versions);
            assertFalse(versions.stream().anyMatch(v -> v.contains("init schema")), "V1 with demo seed must not run on empty DB: " + versions);

            try (Statement st = c.createStatement()) {
                try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM `user`")) {
                    rs.next();
                    assertEquals(0, rs.getInt(1), "fresh schema must not contain demo user");
                }
                try (ResultSet rs = st.executeQuery("SHOW COLUMNS FROM interview_session LIKE 'evaluate_owner'")) {
                    assertTrue(rs.next(), "V4 evaluate_owner column missing");
                }
                try (ResultSet rs = st.executeQuery("SHOW COLUMNS FROM interview_session LIKE 'evaluate_until'")) {
                    assertTrue(rs.next(), "V4 evaluate_until column missing");
                }
                try (ResultSet rs = st.executeQuery("SHOW COLUMNS FROM interview_session LIKE 'evaluate_dispatch_at'")) {
                    assertTrue(rs.next(), "V4 evaluate_dispatch_at column missing");
                }
                try (ResultSet rs = st.executeQuery("SHOW TABLES LIKE 'ai_provider'")) {
                    assertTrue(rs.next(), "V3 ai_provider missing");
                }
            }
        }
    }

    @Test
    void nonEmptySchemaWithoutHistoryIsRejectedNotAdopted() throws Exception {
        try (Connection c = connection(); Statement st = c.createStatement()) {
            st.execute("CREATE TABLE legacy_marker (id INT PRIMARY KEY)");
        }
        Flyway flyway = Flyway.configure()
                .dataSource(database.getJdbcUrl(), database.getUsername(), database.getPassword())
                .locations("classpath:db/migration")
                .baselineOnMigrate(false)
                .baselineVersion("1")
                .validateOnMigrate(true)
                .load();

        assertThrows(FlywayException.class, flyway::migrate);

        try (Connection c = connection(); Statement st = c.createStatement()) {
            try (ResultSet rs = st.executeQuery("SHOW TABLES LIKE 'flyway_schema_history'")) {
                assertFalse(rs.next(), "must not create history table on non-empty schema without baseline");
            }
            int tableCount = 0;
            try (ResultSet rs = st.executeQuery("SHOW TABLES")) {
                while (rs.next()) tableCount++;
            }
            assertEquals(1, tableCount, "must not apply any migration to non-empty schema without history");
        }
    }

    @Test
    void legacyV1V2DatabaseUpgradesThroughV3V4(@TempDir Path legacyDir) throws Exception {
        copyResource("db/migration/V1__init_schema.sql", legacyDir.resolve("V1__init_schema.sql"));
        copyResource("db/migration/V2__normalize_evaluate_status.sql", legacyDir.resolve("V2__normalize_evaluate_status.sql"));
        Flyway legacy = Flyway.configure()
                .dataSource(database.getJdbcUrl(), database.getUsername(), database.getPassword())
                .locations("filesystem:" + legacyDir.toAbsolutePath())
                .baselineOnMigrate(false)
                .load();
        legacy.migrate();

        try (Connection c = connection(); Statement st = c.createStatement()) {
            try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM `user` WHERE phone='13800138000'")) {
                rs.next();
                assertEquals(1, rs.getInt(1), "legacy V1 should seed demo row");
            }
        }

        try (Connection c = connection(); Statement st = c.createStatement()) {
            st.executeUpdate("INSERT INTO interview_session (session_id, user_id, status, evaluate_status) VALUES "
                    + "('legacy-running', 1, 'COMPLETED', 'RUNNING'), ('legacy-unsent', 1, 'COMPLETED', 'PENDING')");
        }

        Flyway current = Flyway.configure()
                .dataSource(database.getJdbcUrl(), database.getUsername(), database.getPassword())
                .locations("classpath:db/migration")
                .baselineOnMigrate(false)
                .baselineVersion("1")
                .validateOnMigrate(true)
                .load();
        current.migrate();
        current.validate();

        try (Connection c = connection(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM interview_session WHERE session_id IN "
                     + "('legacy-running', 'legacy-unsent') AND evaluate_dispatch_at <= NOW() "
                     + "AND evaluate_owner IS NULL AND evaluate_until IS NULL")) {
            assertTrue(rs.next());
            assertEquals(2, rs.getInt(1));
        }

        try (Connection c = connection(); Statement st = c.createStatement()) {
            try (ResultSet rs = st.executeQuery("SELECT status FROM `user` WHERE username='demo' AND phone='13800138000' AND email='demo@example.com'")) {
                assertTrue(rs.next());
                assertEquals(0, rs.getInt(1), "V4 must disable legacy demo account");
            }
            try (ResultSet rs = st.executeQuery("SHOW COLUMNS FROM interview_session LIKE 'evaluate_dispatch_at'")) {
                assertTrue(rs.next());
            }
        }
    }

    private void copyResource(String resource, Path target) throws Exception {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(resource)) {
            Files.writeString(target, new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }
}
