
package com.netwatch.monitoring.scheduler;

import com.netwatch.incident.service.IncidentService;
import com.netwatch.monitoring.service.CheckResultService;
import com.netwatch.probe.model.ProbeResult;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CheckCompletionService {

    private final JdbcTemplate jdbcTemplate;
    private final CheckResultService resultService;
    private final IncidentService incidentService;

    public CheckCompletionService(
            JdbcTemplate jdbcTemplate,
            CheckResultService resultService,
            IncidentService incidentService) {

        this.jdbcTemplate = jdbcTemplate;
        this.resultService = resultService;
        this.incidentService = incidentService;
    }

    @Transactional
    public boolean complete(
            ScheduledCheck check,
            ProbeResult result) {

        String status = result.status().name();

        int updated = jdbcTemplate.update(
                """
                UPDATE monitoring_checks mc
                SET consecutive_failures =
                    CASE
                        WHEN ? = 'DOWN'
                        THEN LEAST(
                            consecutive_failures::bigint + 1,
                            failure_threshold
                        )
                        ELSE 0
                    END,
                    status =
                    CASE
                        WHEN ? = 'UP' THEN 'UP'
                        WHEN ? = 'UNKNOWN' THEN 'UNKNOWN'
                        WHEN consecutive_failures >=
                            failure_threshold - 1
                        THEN 'DOWN'
                        ELSE mc.status
                    END,
                    next_run_at = clock_timestamp()
                        + interval_seconds * INTERVAL '1 second',
                    lease_token = NULL,
                    lease_until = NULL
                FROM devices d
                WHERE mc.device_id = d.id
                  AND mc.id = ?
                  AND mc.lease_token = ?
                  AND mc.lease_until > clock_timestamp()
                  AND mc.enabled = TRUE
                  AND d.enabled = TRUE
                  AND mc.device_id = ?
                  AND mc.check_type = ?
                  AND d.host = ?
                  AND mc.port IS NOT DISTINCT FROM ?
                  AND mc.endpoint IS NOT DISTINCT FROM ?
                  AND mc.timeout_ms = ?
                  AND mc.interval_seconds = ?
                  AND mc.failure_threshold = ?
                """,
                status,
                status,
                status,
                check.checkId(),
                check.leaseToken(),
                check.deviceId(),
                check.checkType().name(),
                check.host(),
                check.port(),
                check.endpoint(),
                check.timeoutMs(),
                check.intervalSeconds(),
                check.failureThreshold()
        );

        if (updated == 0) {

            jdbcTemplate.update(
                    """
                    UPDATE monitoring_checks
                    SET lease_token = NULL,
                        lease_until = NULL
                    WHERE id = ?
                      AND lease_token = ?
                    """,
                    check.checkId(),
                    check.leaseToken()
            );

            return false;
        }

        resultService.save(
                check.checkId(),
                result
        );

        incidentService.processResult(
                check.checkId(),
                result
        );

        return true;
    }
}
