
package com.netwatch.monitoring.scheduler;

import com.netwatch.common.ExecutionLimits;
import com.netwatch.monitoring.enums.CheckType;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class CheckClaimService {

    private final ExecutionLimits limits;
    private final JdbcTemplate jdbcTemplate;

    public CheckClaimService(JdbcTemplate jdbcTemplate,
            ExecutionLimits limits) {
        this.limits = limits;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public List<ScheduledCheck> claimDueChecks(int limit) {

        if (limit < 1 || limit > 1000) {
            throw new IllegalArgumentException(
                    "Invalid batch size"
            );
        }

        UUID token = UUID.randomUUID();

        return jdbcTemplate.query(
                """
                WITH due AS (
                    SELECT
                        mc.id,
                        d.host
                    FROM monitoring_checks mc
                    JOIN devices d
                        ON d.id = mc.device_id
                    WHERE mc.enabled = TRUE
                      AND d.enabled = TRUE
                      AND mc.next_run_at <= CURRENT_TIMESTAMP
                      AND (
                          mc.lease_until IS NULL
                          OR mc.lease_until <= CURRENT_TIMESTAMP
                      )
                    ORDER BY mc.next_run_at, mc.id
                    LIMIT ?
                    FOR UPDATE OF mc SKIP LOCKED
                )
                UPDATE monitoring_checks mc
                SET lease_token = ?,
                    lease_until = CURRENT_TIMESTAMP
                        + (? * INTERVAL '1 second')
                FROM due
                WHERE mc.id = due.id
                RETURNING
                    mc.id,
                    mc.device_id,
                    mc.check_type,
                    due.host,
                    mc.port,
                    mc.endpoint,
                    mc.timeout_ms,
                    mc.interval_seconds,
                    mc.failure_threshold,
                    mc.lease_token
                """,
                (rs, rowNum) -> new ScheduledCheck(
                        rs.getLong("id"),
                        rs.getLong("device_id"),
                        CheckType.valueOf(
                                rs.getString("check_type")
                        ),
                        rs.getString("host"),
                        rs.getObject("port", Integer.class),
                        rs.getString("endpoint"),
                        rs.getInt("timeout_ms"),
                        rs.getInt("interval_seconds"),
                        rs.getInt("failure_threshold"),
                        rs.getObject(
                                "lease_token",
                                UUID.class
                        )
                ),
                limit,
                token, limits.checkLeaseSeconds()
        );
    }
}
