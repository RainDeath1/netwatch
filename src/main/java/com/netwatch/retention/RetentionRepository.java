package com.netwatch.retention;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class RetentionRepository {
    private final JdbcTemplate jdbc;

    public RetentionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // Each statement locks and deletes one batch. Concurrent workers skip locked rows.
    public int deleteOldChecks(int days, int batchSize) {
        return jdbc.update("""
                WITH expired AS (
                    SELECT id FROM check_results
                    WHERE checked_at < CURRENT_TIMESTAMP - (? * INTERVAL '24 hours')
                    ORDER BY checked_at, id LIMIT ? FOR UPDATE SKIP LOCKED
                )
                DELETE FROM check_results r USING expired e WHERE r.id = e.id
                """, days, batchSize);
    }

    public int deleteOldMetrics(int days, int batchSize) {
        return jdbc.update("""
                WITH expired AS (
                    SELECT id FROM metrics
                    WHERE collected_at < CURRENT_TIMESTAMP - (? * INTERVAL '24 hours')
                    ORDER BY collected_at, id LIMIT ? FOR UPDATE SKIP LOCKED
                )
                DELETE FROM metrics m USING expired e WHERE m.id = e.id
                """, days, batchSize);
    }
}
