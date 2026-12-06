
package com.netwatch.monitoring.scheduler;

import com.netwatch.monitoring.enums.CheckType;

import java.util.UUID;

public record ScheduledCheck(

        Long checkId,
        Long deviceId,
        CheckType checkType,
        String host,
        Integer port,
        String endpoint,
        int timeoutMs,
        int intervalSeconds,
        int failureThreshold,
        UUID leaseToken

) {
}
