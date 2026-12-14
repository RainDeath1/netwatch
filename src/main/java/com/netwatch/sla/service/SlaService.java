
package com.netwatch.sla.service;

import com.netwatch.sla.dto.SlaReportResponse;

import com.netwatch.sla.engine.SlaCalculator;
import com.netwatch.sla.engine.SlaCoverageCalculator;
import com.netwatch.sla.engine.SlaStatisticsCalculator;

import com.netwatch.sla.model.CheckObservation;
import com.netwatch.sla.model.OutageInterval;
import com.netwatch.sla.model.SlaCalculation;
import com.netwatch.sla.model.SlaCoverage;
import com.netwatch.sla.model.SlaReliability;
import com.netwatch.sla.model.SlaTargetResult;

import com.netwatch.sla.repository.SlaRepository;
import com.netwatch.sla.repository.SlaRepository.CheckInfo;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Service
@Transactional(
        readOnly = true,
        isolation = Isolation.REPEATABLE_READ
)
public class SlaService {

    private static final Duration MAX_REPORT_PERIOD =
            Duration.ofDays(31);

    private static final BigDecimal HUNDRED =
            BigDecimal.valueOf(100);

    private final SlaRepository repository;

    private final SlaCalculator calculator;

    private final SlaCoverageCalculator coverageCalculator;

    private final SlaStatisticsCalculator statisticsCalculator;

    public SlaService(
            SlaRepository repository,
            SlaCalculator calculator,
            SlaCoverageCalculator coverageCalculator,
            SlaStatisticsCalculator statisticsCalculator) {

        this.repository = repository;

        this.calculator = calculator;

        this.coverageCalculator = coverageCalculator;

        this.statisticsCalculator = statisticsCalculator;
    }

    public SlaReportResponse calculate(
            Long checkId,
            Instant from,
            Instant to,
            BigDecimal targetPercent) {

        validate(
                checkId,
                from,
                to,
                targetPercent
        );

        CheckInfo check = repository
                .findCheckInfo(checkId)

                .orElseThrow(
                        () -> new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Monitoring check not found: "
                                        + checkId
                        )
                );

        Duration maxSampleAge =
                Duration.ofSeconds(
                        check.intervalSeconds() * 2L
                );

        List<OutageInterval> outages =
                repository.findByCheckId(
                        checkId,
                        from,
                        to
                );

        List<CheckObservation> observations =
                repository.findObservations(
                        checkId,
                        from,
                        to
                );

        SlaCalculation incidentCalculation =
                calculator.calculate(
                        from,
                        to,
                        outages
                );

        SlaCoverage coverage =
                coverageCalculator.calculate(
                        from,
                        to,
                        maxSampleAge,
                        observations
                );

        SlaReliability reliability =
                statisticsCalculator.calculateReliability(
                        from,
                        to,
                        outages
                );

        SlaTargetResult target =
                statisticsCalculator.calculateTarget(
                        coverage,
                        targetPercent
                );

        SlaReportResponse.Coverage coverageResponse =
                new SlaReportResponse.Coverage(

                        seconds(coverage.totalDuration()),

                        seconds(coverage.uptime()),

                        seconds(coverage.downtime()),

                        seconds(coverage.unknownDuration()),

                        seconds(coverage.noDataDuration()),

                        seconds(coverage.knownDuration()),

                        coverage.availabilityPercent(),

                        coverage.unavailabilityPercent(),

                        coverage.coveragePercent()
                );

        SlaReportResponse.IncidentSummary incidentResponse =
                new SlaReportResponse.IncidentSummary(

                        incidentCalculation.outageCount(),

                        seconds(incidentCalculation.downtime())
                );

        return new SlaReportResponse(

                check.checkId(),

                check.deviceId(),

                check.checkName(),

                check.checkType(),

                check.enabled(),

                from,

                to,

                check.intervalSeconds(),

                maxSampleAge.toSeconds(),

                coverageResponse,

                incidentResponse,

                reliability,

                target
        );
    }

    private void validate(
            Long checkId,
            Instant from,
            Instant to,
            BigDecimal targetPercent) {

        if (checkId == null || checkId <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid monitoring check ID"
            );
        }

        if (from == null
                || to == null
                || !to.isAfter(from)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid SLA reporting period"
            );
        }

        if (to.isAfter(Instant.now())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Reporting period cannot end in the future"
            );
        }

        if (Duration.between(from, to)
                .compareTo(MAX_REPORT_PERIOD) > 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Maximum reporting period is 31 days"
            );
        }

        if (targetPercent == null

                || targetPercent.signum() <= 0

                || targetPercent.compareTo(HUNDRED) > 0

                || targetPercent.stripTrailingZeros()
                .scale() > 6) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid SLA target percentage"
            );
        }
    }

    private BigDecimal seconds(Duration duration) {

        return BigDecimal.valueOf(
                        duration.getSeconds()
                )

                .add(
                        BigDecimal.valueOf(
                                duration.getNano(),
                                9
                        )
                );
    }
}
