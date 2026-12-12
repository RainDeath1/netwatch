
package com.netwatch.snmp.metrics;

import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.snmp.client.SnmpQueryClient;
import com.netwatch.snmp.service.SystemMetricService;
import com.netwatch.snmp.service.SystemMetricService.SystemSample;

import org.snmp4j.smi.Integer32;
import org.snmp4j.smi.OID;
import org.snmp4j.smi.TimeTicks;
import org.snmp4j.smi.Variable;
import org.snmp4j.smi.VariableBinding;

import org.springframework.stereotype.Service;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.netwatch.snmp.service.SystemMetricService.*;

@Service
public class SnmpSystemMetricsCollector {

    private static final String HR_PROCESSOR_LOAD =
            "1.3.6.1.2.1.25.3.3.1.2";

    private static final String HR_STORAGE_TYPE =
            "1.3.6.1.2.1.25.2.3.1.2";

    private static final String HR_STORAGE_RAM =
            "1.3.6.1.2.1.25.2.1.2";

    private static final String HR_STORAGE_UNITS =
            "1.3.6.1.2.1.25.2.3.1.4";

    private static final String HR_STORAGE_SIZE =
            "1.3.6.1.2.1.25.2.3.1.5";

    private static final String HR_STORAGE_USED =
            "1.3.6.1.2.1.25.2.3.1.6";

    private static final String HR_SYSTEM_UPTIME =
            "1.3.6.1.2.1.25.1.1.0";

    private static final String SYS_UP_TIME =
            "1.3.6.1.2.1.1.3.0";

    private final SnmpQueryClient client;

    private final SystemMetricService metricService;

    public SnmpSystemMetricsCollector(
            SnmpQueryClient client,
            SystemMetricService metricService) {

        this.client = client;
        this.metricService = metricService;
    }

    public CollectionResult collect(
            ProbeTarget target) throws IOException {

        Long deviceId = target.deviceId();

        if (deviceId == null) {

            throw new IllegalArgumentException(
                    "Device ID is required"
            );
        }

        List<SystemSample> samples =
                new ArrayList<>();

        long uptimeBefore =
                readUptime(target, SYS_UP_TIME);

        collectCpu(target, samples);

        collectMemory(target, samples);

        long systemUptime =
                readUptime(target, HR_SYSTEM_UPTIME);

        long uptimeAfter =
                readUptime(target, SYS_UP_TIME);

        if (uptimeAfter < uptimeBefore) {

            throw new IOException(
                    "Agent restarted during collection"
            );
        }

        samples.add(
                new SystemSample(
                        SYSTEM_UPTIME,
                        BigDecimal.valueOf(systemUptime, 2),
                        "seconds"
                )
        );

        samples.add(
                new SystemSample(
                        AGENT_UPTIME,
                        BigDecimal.valueOf(uptimeAfter, 2),
                        "seconds"
                )
        );

        Instant collectedAt = Instant.now()
                .truncatedTo(ChronoUnit.MICROS);

        int saved = metricService.saveSamples(
                deviceId,
                collectedAt,
                samples
        );

        return new CollectionResult(
                deviceId,
                saved,
                collectedAt
        );
    }

    private void collectCpu(
            ProbeTarget target,
            List<SystemSample> samples)
            throws IOException {

        List<VariableBinding> processors =
                client.walk(
                        target,
                        HR_PROCESSOR_LOAD
                );

        if (processors.isEmpty()) {

            return;
        }

        long sum = 0;

        Set<Integer> indexes =
                new HashSet<>();

        for (VariableBinding binding : processors) {

            int index = extractIndex(
                    binding,
                    HR_PROCESSOR_LOAD
            );

            if (!indexes.add(index)) {

                throw new IOException(
                        "Duplicate processor index"
                );
            }

            if (!(binding.getVariable()
                    instanceof Integer32 load)) {

                throw new IOException(
                        "Invalid CPU metric type"
                );
            }

            int value = load.getValue();

            if (value < 0 || value > 100) {

                throw new IOException(
                        "Invalid CPU utilization"
                );
            }

            sum += value;
        }

        BigDecimal average =
                BigDecimal.valueOf(sum)
                        .divide(
                                BigDecimal.valueOf(
                                        processors.size()
                                ),
                                6,
                                RoundingMode.HALF_UP
                        );

        samples.add(
                new SystemSample(
                        CPU_UTILIZATION,
                        average,
                        "%"
                )
        );
    }

    private void collectMemory(
            ProbeTarget target,
            List<SystemSample> samples)
            throws IOException {

        List<VariableBinding> storageTypes =
                client.walk(
                        target,
                        HR_STORAGE_TYPE
                );

        Integer ramIndex = null;

        OID ramType = new OID(HR_STORAGE_RAM);

        for (VariableBinding binding : storageTypes) {

            int index = extractIndex(
                    binding,
                    HR_STORAGE_TYPE
            );

            if (!(binding.getVariable()
                    instanceof OID type)) {

                throw new IOException(
                        "Invalid storage type"
                );
            }

            if (ramType.equals(type)) {

                if (ramIndex != null) {

                    throw new IOException(
                            "Multiple physical memory entries"
                    );
                }

                ramIndex = index;
            }
        }

        if (ramIndex == null) {

            return;
        }

        long units = readInteger(
                target,
                HR_STORAGE_UNITS + "." + ramIndex
        );

        long size = readInteger(
                target,
                HR_STORAGE_SIZE + "." + ramIndex
        );

        long used = readInteger(
                target,
                HR_STORAGE_USED + "." + ramIndex
        );

        if (units <= 0
                || size <= 0
                || used < 0
                || used > size) {

            throw new IOException(
                    "Invalid physical memory values"
            );
        }

        BigDecimal totalBytes =
                BigDecimal.valueOf(size)
                        .multiply(
                                BigDecimal.valueOf(units)
                        );

        BigDecimal usedBytes =
                BigDecimal.valueOf(used)
                        .multiply(
                                BigDecimal.valueOf(units)
                        );

        BigDecimal freeBytes =
                totalBytes.subtract(usedBytes);

        BigDecimal utilization =
                usedBytes
                        .multiply(BigDecimal.valueOf(100))
                        .divide(
                                totalBytes,
                                6,
                                RoundingMode.HALF_UP
                        );

        samples.add(
                new SystemSample(
                        MEMORY_TOTAL,
                        totalBytes,
                        "bytes"
                )
        );

        samples.add(
                new SystemSample(
                        MEMORY_USED,
                        usedBytes,
                        "bytes"
                )
        );

        samples.add(
                new SystemSample(
                        MEMORY_FREE,
                        freeBytes,
                        "bytes"
                )
        );

        samples.add(
                new SystemSample(
                        MEMORY_UTILIZATION,
                        utilization,
                        "%"
                )
        );
    }

    private long readInteger(
            ProbeTarget target,
            String oid) throws IOException {

        Variable variable = client
                .get(target, oid)
                .getVariable();

        if (!(variable instanceof Integer32 value)) {

            throw new IOException(
                    "Invalid integer system metric"
            );
        }

        return value.getValue();
    }

    private long readUptime(
            ProbeTarget target,
            String oid) throws IOException {

        Variable variable = client
                .get(target, oid)
                .getVariable();

        if (!(variable instanceof TimeTicks ticks)) {

            throw new IOException(
                    "Invalid system uptime"
            );
        }

        return ticks.getValue();
    }

    private int extractIndex(
            VariableBinding binding,
            String rootOid) throws IOException {

        OID root = new OID(rootOid);

        OID oid = binding.getOid();

        if (!oid.startsWith(root)
                || oid.size() != root.size() + 1) {

            throw new IOException(
                    "Invalid system metric OID"
            );
        }

        int index = oid.get(oid.size() - 1);

        if (index <= 0) {

            throw new IOException(
                    "Invalid system metric index"
            );
        }

        return index;
    }

    public record CollectionResult(
            Long deviceId,
            int savedMetrics,
            Instant collectedAt
    ) {
    }
}
