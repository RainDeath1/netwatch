package com.netwatch.retention;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class RetentionIntegrationTest {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    @Test
    void rejectsUnsafeSettings() {
        assertThrows(IllegalArgumentException.class, () -> new RetentionPolicy(0, 90, 1));
        assertThrows(IllegalArgumentException.class, () -> new RetentionPolicy(90, -1, 1));
        assertThrows(IllegalArgumentException.class, () -> new RetentionPolicy(90, 90, 0));
        assertThrows(IllegalArgumentException.class, () -> new RetentionPolicy(90, 90, 100001));
    }

    @Test
    void deletesOldestFirstAndRespectsIndependentWindows() {
        var db = new JdbcTemplate(new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
        db.execute("CREATE TABLE check_results(id bigint PRIMARY KEY, checked_at timestamptz)");
        db.execute("CREATE TABLE metrics(id bigint PRIMARY KEY, collected_at timestamptz)");
        db.update("""
                INSERT INTO check_results VALUES
                  (1, now() - interval '100 days'), (2, now() - interval '50 days'), (3, now())
                """);
        db.update("INSERT INTO metrics SELECT * FROM check_results");
        var scheduler = new RetentionScheduler(new RetentionRepository(db), new RetentionPolicy(30, 90, 1));
        scheduler.clean();
        assertEquals(List.of(2L, 3L), db.queryForList("SELECT id FROM check_results ORDER BY id", Long.class));
        scheduler.clean();
        scheduler.clean();
        assertEquals(List.of(3L), db.queryForList("SELECT id FROM check_results", Long.class));
        assertEquals(List.of(2L, 3L), db.queryForList("SELECT id FROM metrics ORDER BY id", Long.class));
    }
}
