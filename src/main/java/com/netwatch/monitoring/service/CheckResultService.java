
package com.netwatch.monitoring.service;

import com.netwatch.monitoring.model.CheckResult;
import com.netwatch.monitoring.enums.CheckStatus;
import com.netwatch.probe.model.ProbeResult;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;

@Service
public class CheckResultService {

    private final JdbcTemplate jdbcTemplate;

    public CheckResultService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public CheckResult save(
            Long checkId,
            ProbeResult result) {

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO check_results (
                    check_id,
                    status,
                    response_time_ms,
                    error_message,
                    checked_at
                )
                VALUES (?, ?, ?, ?, clock_timestamp())
                RETURNING
                    id,
                    check_id,
                    status,
                    response_time_ms,
                    error_message,
                    checked_at
                """,
                (rs, rowNum) -> new CheckResult(
                        rs.getLong("id"),
                        rs.getLong("check_id"),
                        CheckStatus.valueOf(
                                rs.getString("status")
                        ),
                        rs.getObject(
                                "response_time_ms",
                                Long.class
                        ),
                        rs.getString("error_message"),
                        rs.getObject(
                                "checked_at",
                                OffsetDateTime.class
                        ).toInstant()
                ),
                checkId,
                result.status().name(),
                result.durationMs(),
                result.errorMessage()
        );
    }
}
