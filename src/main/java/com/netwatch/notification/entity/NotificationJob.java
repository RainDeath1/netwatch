
package com.netwatch.notification.entity;

import com.netwatch.notification.enums.NotificationChannel;
import com.netwatch.notification.enums.NotificationEventType;
import com.netwatch.notification.enums.NotificationStatus;

import java.time.Instant;
import java.util.UUID;

public record NotificationJob(

        Long id,
        Long incidentId,
        Long settingId,

        NotificationChannel channel,

        String recipient,

        NotificationEventType eventType,

        String message,

        NotificationStatus status,

        String errorMessage,

        int attemptCount,

        Instant nextAttemptAt,
        Instant lastAttemptAt,
        Instant lockedUntil,

        UUID claimToken,

        Instant createdAt,
        Instant sentAt

) {
}
