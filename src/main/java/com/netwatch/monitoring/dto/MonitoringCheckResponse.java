
package com.netwatch.monitoring.dto;

import com.netwatch.monitoring.enums.CheckStatus;
import com.netwatch.monitoring.enums.CheckType;

import java.time.Instant;

public record MonitoringCheckResponse(

        Long id,
        Long deviceId,
        String deviceName,
        String deviceHost,
        String name,
        CheckType checkType,
        Integer port,
        String endpoint,
        int intervalSeconds,
        int timeoutMs,
        int failureThreshold,
        boolean enabled,
        CheckStatus status,
        Instant createdAt

) {
}
