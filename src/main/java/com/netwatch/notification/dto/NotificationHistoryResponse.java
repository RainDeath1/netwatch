
package com.netwatch.notification.dto;

import com.netwatch.notification.entity.NotificationJob;
import com.netwatch.notification.enums.NotificationChannel;
import com.netwatch.notification.enums.NotificationEventType;
import com.netwatch.notification.enums.NotificationStatus;

import java.time.Instant;

public record NotificationHistoryResponse(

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
        Instant createdAt,
        Instant sentAt

) {

    public static NotificationHistoryResponse from(
            NotificationJob job) {

        return new NotificationHistoryResponse(

                job.id(),
                job.incidentId(),
                job.settingId(),
                job.channel(),
                job.recipient(),
                job.eventType(),
                job.message(),
                job.status(),
                job.errorMessage(),
                job.attemptCount(),
                job.nextAttemptAt(),
                job.lastAttemptAt(),
                job.createdAt(),
                job.sentAt()
        );
    }
}
