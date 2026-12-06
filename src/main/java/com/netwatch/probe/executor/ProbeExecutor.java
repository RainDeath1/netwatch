
package com.netwatch.probe.executor;

import com.netwatch.monitoring.enums.CheckType;
import com.netwatch.probe.protocol.Probe;
import com.netwatch.probe.model.ProbeResult;
import com.netwatch.probe.model.ProbeTarget;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ProbeExecutor {

    private final Map<CheckType, Probe> probes;

    public ProbeExecutor(List<Probe> probes) {

        this.probes = probes.stream()
                .collect(Collectors.toUnmodifiableMap(
                        Probe::type,
                        Function.identity()
                ));
    }

    public ProbeResult execute(
            CheckType type,
            ProbeTarget target) {

        if (type == null || target == null) {
            return ProbeResult.unknown(
                    "Invalid probe parameters"
            );
        }

        Probe probe = probes.get(type);

        if (probe == null) {

            return ProbeResult.unknown(
                    "Unsupported check type: " + type
            );
        }

        return probe.execute(target);
    }
}
