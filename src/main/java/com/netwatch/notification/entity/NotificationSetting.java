
package com.netwatch.notification.entity;

import com.netwatch.incident.enums.IncidentSeverity;
import com.netwatch.notification.enums.NotificationChannel;

import java.time.Instant;

public record NotificationSetting(

        Long id,

        String name,

        NotificationChannel channel,

        String recipient,

        IncidentSeverity minSeverity,

        boolean enabled,

        boolean notifyOnRecovery,

        Instant createdAt

) {
}
