
package com.netwatch.snmp.service;

import com.netwatch.snmp.entity.Metric;
import com.netwatch.snmp.repository.MetricRepository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;

import java.time.Duration;
import java.time.Instant;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
public class TrafficMetricService {

    public static final String IN_OCTETS =
            "interface.in.octets";

    public static final String OUT_OCTETS =
            "interface.out.octets";

    public static final String IN_BPS =
            "interface.in.bps";

    public static final String OUT_BPS =
            "interface.out.bps";

    public static final String IN_ERRORS =
            "interface.in.errors";

    public static final String OUT_ERRORS =
            "interface.out.errors";

    public static final String IN_DISCARDS =
            "interface.in.discards";

    public static final String OUT_DISCARDS =
            "interface.out.discards";

    public static final String IN_UTILIZATION =
            "interface.in.utilization";

    public static final String OUT_UTILIZATION =
            "interface.out.utilization";

    public static final String UPTIME =
            "interface.agent.uptime";

    public static final String DISCONTINUITY =
            "interface.counter.discontinuity";

    private final MetricRepository repository;
    private final JdbcTemplate jdbcTemplate;

    public TrafficMetricService(
            MetricRepository repository,
            JdbcTemplate jdbcTemplate) {

        this.repository = repository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public int saveSamples(
            Long deviceId,
            Instant collectedAt,
            long uptimeTicks,
            List<TrafficSample> samples) {

        jdbcTemplate.queryForObject(
                """
                SELECT id
                FROM devices
                WHERE id = ?
                FOR UPDATE
                """,
                Long.class,
                deviceId
        );

        List<Metric> metrics = new ArrayList<>();

        BigDecimal uptime =
                BigDecimal.valueOf(uptimeTicks);

        for (TrafficSample sample : samples) {

            Long interfaceId = sample.interfaceId();

            addOptionalCounter(
                    metrics, deviceId, interfaceId,
                    IN_ERRORS, sample.inErrors(), collectedAt
            );

            addOptionalCounter(
                    metrics, deviceId, interfaceId,
                    OUT_ERRORS, sample.outErrors(), collectedAt
            );

            addOptionalCounter(
                    metrics, deviceId, interfaceId,
                    IN_DISCARDS, sample.inDiscards(), collectedAt
            );

            addOptionalCounter(
                    metrics, deviceId, interfaceId,
                    OUT_DISCARDS, sample.outDiscards(), collectedAt
            );

            Optional<Metric> previousIn =
                    latest(deviceId, interfaceId, IN_OCTETS);

            Optional<Metric> previousOut =
                    latest(deviceId, interfaceId, OUT_OCTETS);

            Optional<Metric> previousUptime =
                    latest(deviceId, interfaceId, UPTIME);

            Optional<Metric> previousDiscontinuity =
                    latest(deviceId, interfaceId, DISCONTINUITY);

            if (previousIn.isPresent()
                    && !collectedAt.isAfter(
                    previousIn.get().getCollectedAt())) {

                throw new IllegalStateException(
                        "Stale traffic sample"
                );
            }

            if (previousOut.isPresent()
                    && !collectedAt.isAfter(
                    previousOut.get().getCollectedAt())) {

                throw new IllegalStateException(
                        "Stale traffic sample"
                );
            }

            addMetric(
                    metrics,
                    deviceId,
                    interfaceId,
                    IN_OCTETS,
                    sample.inOctets(),
                    "bytes",
                    collectedAt
            );

            addMetric(
                    metrics,
                    deviceId,
                    interfaceId,
                    OUT_OCTETS,
                    sample.outOctets(),
                    "bytes",
                    collectedAt
            );

            addMetric(
                    metrics,
                    deviceId,
                    interfaceId,
                    UPTIME,
                    uptime,
                    "centiseconds",
                    collectedAt
            );

            if (sample.discontinuityTicks() != null) {

                addMetric(
                        metrics,
                        deviceId,
                        interfaceId,
                        DISCONTINUITY,
                        sample.discontinuityTicks(),
                        "centiseconds",
                        collectedAt
                );
            }

            if (previousIn.isEmpty()
                    || previousOut.isEmpty()
                    || previousUptime.isEmpty()
                    || previousDiscontinuity.isEmpty()
                    || sample.discontinuityTicks() == null) {

                continue;
            }

            Instant previousTime =
                    previousIn.get().getCollectedAt();

            if (!previousTime.equals(
                    previousOut.get().getCollectedAt())
                    || !previousTime.equals(
                    previousUptime.get().getCollectedAt())
                    || !previousTime.equals(
                    previousDiscontinuity.get().getCollectedAt())) {

                continue;
            }

            if (uptime.compareTo(
                    previousUptime.get().getMetricValue()) <= 0) {

                continue;
            }

            if (sample.discontinuityTicks().compareTo(
                    previousDiscontinuity.get()
                            .getMetricValue()) != 0) {

                continue;
            }


            calculateRate(
                    previousIn.get().getMetricValue(),
                    sample.inOctets(),
                    previousTime,
                    collectedAt
            ).ifPresent(rate ->
                    addRateMetrics(
                            metrics,
                            deviceId,
                            interfaceId,
                            IN_BPS,
                            IN_UTILIZATION,
                            rate,
                            sample.speedBps(),
                            collectedAt
                    )
            );

            calculateRate(
                    previousOut.get().getMetricValue(),
                    sample.outOctets(),
                    previousTime,
                    collectedAt
            ).ifPresent(rate ->
                    addRateMetrics(
                            metrics,
                            deviceId,
                            interfaceId,
                            OUT_BPS,
                            OUT_UTILIZATION,
                            rate,
                            sample.speedBps(),
                            collectedAt
                    )
            );

        }

        repository.saveAll(metrics);

        return metrics.size();
    }

    public static Optional<BigDecimal> calculateRate(
            BigDecimal previous,
            BigDecimal current,
            Instant previousTime,
            Instant currentTime) {

        if (previous == null
                || current == null
                || previous.signum() < 0
                || current.signum() < 0
                || current.compareTo(previous) < 0
                || !currentTime.isAfter(previousTime)) {

            return Optional.empty();
        }

        Duration duration = Duration.between(
                previousTime,
                currentTime
        );

        BigDecimal seconds =
                BigDecimal.valueOf(duration.getSeconds())
                        .add(
                                BigDecimal.valueOf(
                                        duration.getNano(),
                                        9
                                )
                        );

        BigDecimal rate = current
                .subtract(previous)
                .multiply(BigDecimal.valueOf(8))
                .divide(
                        seconds,
                        6,
                        RoundingMode.HALF_UP
                );

        return Optional.of(rate);
    }


    private void addOptionalCounter(
            List<Metric> metrics,
            Long deviceId,
            Long interfaceId,
            String metricName,
            BigDecimal value,
            Instant collectedAt) {

        if (value != null && value.signum() >= 0) {

            addMetric(
                    metrics,
                    deviceId,
                    interfaceId,
                    metricName,
                    value,
                    "packets",
                    collectedAt
            );
        }
    }

    public static Optional<BigDecimal> calculateUtilization(
            BigDecimal trafficBps,
            Long speedBps) {

        if (trafficBps == null
                || trafficBps.signum() < 0
                || speedBps == null
                || speedBps <= 0) {

            return Optional.empty();
        }

        return Optional.of(
                trafficBps
                        .multiply(BigDecimal.valueOf(100))
                        .divide(
                                BigDecimal.valueOf(speedBps),
                                6,
                                RoundingMode.HALF_UP
                        )
        );
    }

    private void addRateMetrics(
            List<Metric> metrics,
            Long deviceId,
            Long interfaceId,
            String rateName,
            String utilizationName,
            BigDecimal rate,
            Long speedBps,
            Instant collectedAt) {

        addMetric(
                metrics,
                deviceId,
                interfaceId,
                rateName,
                rate,
                "bps",
                collectedAt
        );

        calculateUtilization(rate, speedBps)
                .ifPresent(utilization ->
                        addMetric(
                                metrics,
                                deviceId,
                                interfaceId,
                                utilizationName,
                                utilization,
                                "%",
                                collectedAt
                        )
                );
    }


    private Optional<Metric> latest(
            Long deviceId,
            Long interfaceId,
            String metricName) {

        return repository
                .findFirstByDeviceIdAndInterfaceIdAndMetricNameOrderByCollectedAtDescIdDesc(
                        deviceId,
                        interfaceId,
                        metricName
                );
    }

    private void addMetric(
            List<Metric> metrics,
            Long deviceId,
            Long interfaceId,
            String metricName,
            BigDecimal value,
            String unit,
            Instant collectedAt) {

        metrics.add(
                new Metric(
                        deviceId,
                        interfaceId,
                        metricName,
                        value,
                        unit,
                        collectedAt
                )
        );
    }

    public record TrafficSample(
            Long interfaceId,
            BigDecimal inOctets,
            BigDecimal outOctets,
            BigDecimal discontinuityTicks,
            Long speedBps,
            BigDecimal inErrors,
            BigDecimal outErrors,
            BigDecimal inDiscards,
            BigDecimal outDiscards
    ) {

        public TrafficSample(
                Long interfaceId,
                BigDecimal inOctets,
                BigDecimal outOctets,
                BigDecimal discontinuityTicks) {

            this(
                    interfaceId,
                    inOctets,
                    outOctets,
                    discontinuityTicks,
                    null,
                    null,
                    null,
                    null,
                    null
            );
        }
    }
}
