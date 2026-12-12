
package com.netwatch.notification.dto;

import com.netwatch.incident.enums.IncidentSeverity;
import com.netwatch.notification.enums.NotificationChannel;

import jakarta.validation.constraints.*;

public record NotificationSettingRequest(

        @NotBlank
        @Size(max = 100)
        String name,

        @NotNull
        NotificationChannel channel,

        @NotBlank
        @Size(max = 255)
        String recipient,

        @NotNull
        IncidentSeverity minSeverity,

        @NotNull
        Boolean enabled,

        @NotNull
        Boolean notifyOnRecovery

) {
}
