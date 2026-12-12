
package com.netwatch.incident.dto;

import com.netwatch.incident.enums.IncidentSeverity;
import com.netwatch.incident.enums.IncidentStatus;
import com.netwatch.monitoring.enums.CheckType;

import java.time.Instant;

public record IncidentResponse(

        Long id,
        Long checkId,
        Long deviceId,
        String deviceName,
        String deviceHost,
        String checkName,
        CheckType checkType,
        String title,
        String description,
        IncidentSeverity severity,
        IncidentStatus status,
        Instant openedAt,
        Instant resolvedAt,
        Long durationSeconds,

        Long triggerId,
        String triggerName,
        String metricName,
        Long interfaceId,
        String sourceType

) {
}
