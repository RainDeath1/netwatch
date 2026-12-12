
package com.netwatch.incident.service;

import com.netwatch.incident.enums.IncidentSeverity;
import com.netwatch.monitoring.enums.CheckStatus;
import com.netwatch.probe.model.ProbeResult;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.math.BigDecimal;

@Service
public class IncidentService {

    private final JdbcTemplate jdbcTemplate;

    public IncidentService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void processResult(
            Long checkId,
            ProbeResult result) {

        if (result.status() == CheckStatus.DOWN) {

            openIncident(checkId, result.errorMessage());

        } else if (result.status() == CheckStatus.UP) {

            resolveIncident(checkId);
        }
    }

    private void openIncident(
            Long checkId,
            String errorMessage) {

        jdbcTemplate.update(
                """
                INSERT INTO incidents (
                    check_id,
                    title,
                    description,
                    severity,
                    status,
                    opened_at
                )
                SELECT
                    mc.id,
                    'Monitoring check failed: ' || mc.name,
                    ?,
                    mc.incident_severity,
                    'OPEN',
                    clock_timestamp()
                FROM monitoring_checks mc
                WHERE mc.id = ?
                  AND mc.status = 'DOWN'
                ON CONFLICT (check_id)
                    WHERE status = 'OPEN'
                DO NOTHING
                """,
                errorMessage,
                checkId
        );
    }

    private void resolveIncident(Long checkId) {

        jdbcTemplate.update(
                """
                UPDATE incidents
                SET status = 'RESOLVED',
                    resolved_at = clock_timestamp()
                WHERE check_id = ?
                  AND status = 'OPEN'
                """,
                checkId
        );
    }

    @Transactional(readOnly = true)
    public IncidentSeverity getSeverity(Long checkId) {

        List<String> values = jdbcTemplate.query(
                """
                SELECT incident_severity
                FROM monitoring_checks
                WHERE id = ?
                """,
                (rs, rowNum) ->
                        rs.getString("incident_severity"),
                checkId
        );

        if (values.isEmpty()) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Monitoring check not found: " + checkId
            );
        }

        return IncidentSeverity.valueOf(
                values.getFirst()
        );
    }

    @Transactional
    public void updateSeverity(
            Long checkId,
            IncidentSeverity severity) {

        int updated = jdbcTemplate.update(
                """
                UPDATE monitoring_checks
                SET incident_severity = ?
                WHERE id = ?
                """,
                severity.name(),
                checkId
        );

        if (updated == 0) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Monitoring check not found: " + checkId
            );
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean openMetricIncident(
            Long triggerId,
            BigDecimal observedValue) {

        int inserted = jdbcTemplate.update(
                """
                INSERT INTO incidents (
                    trigger_id,
                    title,
                    description,
                    severity,
                    status,
                    opened_at
                )
                SELECT
                    mt.id,
                    LEFT('Metric trigger: ' || mt.name, 255),
                    'Metric: ' || mt.metric_name
                        || '; value: ' || ?
                        || '; operator: ' || mt.comparison_operator
                        || '; threshold: ' || mt.threshold_value,
                    mt.severity,
                    'OPEN',
                    clock_timestamp()
                FROM metric_triggers mt
                WHERE mt.id = ?
                  AND mt.enabled = TRUE
                ON CONFLICT (trigger_id)
                    WHERE status = 'OPEN'
                DO NOTHING
                """,
                observedValue.toPlainString(),
                triggerId
        );

        return inserted == 1;
    }


    @Transactional(propagation = Propagation.MANDATORY)
    public boolean resolveMetricIncident(Long triggerId) {

        int updated = jdbcTemplate.update(
                """
                UPDATE incidents
                SET status = 'RESOLVED',
                    resolved_at = GREATEST(
                        clock_timestamp(),
                        opened_at
                    )
                WHERE trigger_id = ?
                  AND status = 'OPEN'
                """,
                triggerId
        );

        return updated == 1;
    }

}
