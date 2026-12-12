
package com.netwatch.snmp.service;

import com.netwatch.snmp.entity.Metric;
import com.netwatch.snmp.repository.MetricRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Service
public class SystemMetricService {

    public static final String CPU_UTILIZATION =
            "system.cpu.utilization";

    public static final String MEMORY_TOTAL =
            "system.memory.total";

    public static final String MEMORY_USED =
            "system.memory.used";

    public static final String MEMORY_FREE =
            "system.memory.free";

    public static final String MEMORY_UTILIZATION =
            "system.memory.utilization";

    public static final String SYSTEM_UPTIME =
            "system.uptime";

    public static final String AGENT_UPTIME =
            "system.agent.uptime";

    private final MetricRepository repository;

    public SystemMetricService(
            MetricRepository repository) {

        this.repository = repository;
    }

    @Transactional
    public int saveSamples(
            Long deviceId,
            Instant collectedAt,
            List<SystemSample> samples) {

        if (deviceId == null) {

            throw new IllegalArgumentException(
                    "Device ID is required"
            );
        }

        List<Metric> metrics = samples.stream()
                .map(sample -> new Metric(
                        deviceId,
                        null,
                        sample.name(),
                        sample.value(),
                        sample.unit(),
                        collectedAt
                ))
                .toList();

        repository.saveAll(metrics);

        return metrics.size();
    }

    public record SystemSample(
            String name,
            BigDecimal value,
            String unit
    ) {
    }
}
