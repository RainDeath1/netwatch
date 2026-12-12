
package com.netwatch.snmp.metrics;

import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.snmp.client.SnmpQueryClient;
import com.netwatch.snmp.entity.NetworkInterface;
import com.netwatch.snmp.service.NetworkInterfaceService;
import com.netwatch.snmp.service.TrafficMetricService;
import com.netwatch.snmp.service.TrafficMetricService.TrafficSample;

import org.snmp4j.smi.Counter32;
import org.snmp4j.smi.Counter64;
import org.snmp4j.smi.TimeTicks;
import org.snmp4j.smi.OID;
import org.snmp4j.smi.Variable;
import org.snmp4j.smi.VariableBinding;

import org.springframework.stereotype.Service;

import java.io.IOException;
import java.math.BigDecimal;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class SnmpTrafficCollector {

    private static final String IF_HC_IN_OCTETS =
            "1.3.6.1.2.1.31.1.1.1.6";

    private static final String IF_HC_OUT_OCTETS =
            "1.3.6.1.2.1.31.1.1.1.10";

    private static final String IF_DISCONTINUITY =
            "1.3.6.1.2.1.31.1.1.1.19";

    private static final String IF_IN_ERRORS =
            "1.3.6.1.2.1.2.2.1.14";

    private static final String IF_OUT_ERRORS =
            "1.3.6.1.2.1.2.2.1.20";

    private static final String IF_IN_DISCARDS =
            "1.3.6.1.2.1.2.2.1.13";

    private static final String IF_OUT_DISCARDS =
            "1.3.6.1.2.1.2.2.1.19";

    private static final String SYS_UP_TIME =
            "1.3.6.1.2.1.1.3.0";

    private final SnmpQueryClient client;
    private final NetworkInterfaceService interfaceService;
    private final TrafficMetricService metricService;

    public SnmpTrafficCollector(
            SnmpQueryClient client,
            NetworkInterfaceService interfaceService,
            TrafficMetricService metricService) {

        this.client = client;
        this.interfaceService = interfaceService;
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

        List<NetworkInterface> interfaces =
                interfaceService.findByDeviceId(deviceId);

        if (interfaces.isEmpty()) {

            throw new IllegalStateException(
                    "Interface discovery is required"
            );
        }

        long uptimeBefore = readUptime(target);

        Map<Integer, BigDecimal> incoming =
                readColumn(
                        target,
                        IF_HC_IN_OCTETS,
                        Counter64.class
                );

        Map<Integer, BigDecimal> outgoing =
                readColumn(
                        target,
                        IF_HC_OUT_OCTETS,
                        Counter64.class
                );

        Map<Integer, BigDecimal> discontinuity =
                readColumn(
                        target,
                        IF_DISCONTINUITY,
                        TimeTicks.class
                );

        Map<Integer, BigDecimal> inErrors =
                readColumn(
                        target,
                        IF_IN_ERRORS,
                        Counter32.class
                );

        Map<Integer, BigDecimal> outErrors =
                readColumn(
                        target,
                        IF_OUT_ERRORS,
                        Counter32.class
                );

        Map<Integer, BigDecimal> inDiscards =
                readColumn(
                        target,
                        IF_IN_DISCARDS,
                        Counter32.class
                );

        Map<Integer, BigDecimal> outDiscards =
                readColumn(
                        target,
                        IF_OUT_DISCARDS,
                        Counter32.class
                );

        long uptimeAfter = readUptime(target);

        if (uptimeAfter < uptimeBefore) {

            throw new IOException(
                    "Agent restarted during collection"
            );
        }

        Instant collectedAt = Instant.now()
                .truncatedTo(ChronoUnit.MICROS);

        List<TrafficSample> samples =
                new ArrayList<>();

        for (NetworkInterface item : interfaces) {

            Integer index = item.getInterfaceIndex();

            BigDecimal in = incoming.get(index);
            BigDecimal out = outgoing.get(index);

            if (in == null || out == null) {

                continue;
            }

            samples.add(
                    new TrafficSample(
                            item.getId(),
                            in,
                            out,
                            discontinuity.get(index),
                            item.getSpeedBps(),
                            inErrors.get(index),
                            outErrors.get(index),
                            inDiscards.get(index),
                            outDiscards.get(index)
                    )
            );
        }

        if (samples.isEmpty()) {

            throw new IOException(
                    "No interface traffic counters received"
            );
        }

        int saved = metricService.saveSamples(
                deviceId,
                collectedAt,
                uptimeAfter,
                samples
        );

        return new CollectionResult(
                deviceId,
                samples.size(),
                saved,
                collectedAt
        );
    }

    private long readUptime(
            ProbeTarget target) throws IOException {

        Variable variable = client
                .get(target, SYS_UP_TIME)
                .getVariable();

        if (!(variable instanceof TimeTicks ticks)) {

            throw new IOException(
                    "Invalid agent uptime"
            );
        }

        return ticks.getValue();
    }

    private Map<Integer, BigDecimal> readColumn(
            ProbeTarget target,
            String rootOid,
            Class<? extends Variable> expectedType)
            throws IOException {

        Map<Integer, BigDecimal> result =
                new HashMap<>();

        OID root = new OID(rootOid);

        for (VariableBinding binding :
                client.walk(target, rootOid)) {

            OID oid = binding.getOid();

            if (!oid.startsWith(root)
                    || oid.size() != root.size() + 1) {

                throw new IOException(
                        "Invalid traffic counter OID"
                );
            }

            int index = oid.get(oid.size() - 1);

            if (index <= 0) {

                throw new IOException(
                        "Invalid interface index"
                );
            }

            Variable variable = binding.getVariable();

            if (!expectedType.isInstance(variable)) {

                throw new IOException(
                        "Unexpected SNMP counter type"
                );
            }

            BigDecimal value;

            if (variable instanceof Counter64 counter) {

                value = new BigDecimal(
                        Long.toUnsignedString(
                                counter.getValue()
                        )
                );

            } else if (variable instanceof Counter32 counter) {

                value = BigDecimal.valueOf(
                        counter.getValue()
                );

            } else if (variable instanceof TimeTicks ticks) {

                value = BigDecimal.valueOf(
                        ticks.getValue()
                );

            } else {

                throw new IOException(
                        "Unsupported SNMP counter type"
                );
            }

            if (result.putIfAbsent(index, value) != null) {

                throw new IOException(
                        "Duplicate interface counter"
                );
            }
        }

        return result;
    }

    public record CollectionResult(
            Long deviceId,
            int collectedInterfaces,
            int savedMetrics,
            Instant collectedAt
    ) {
    }
}
