
package com.netwatch.monitoring.dto;

import com.netwatch.monitoring.enums.CheckType;
import jakarta.validation.constraints.*;

public record MonitoringCheckRequest(

        @NotNull
        @Positive
        Long deviceId,

        @NotBlank
        @Size(max = 100)
        String name,

        @NotNull
        CheckType checkType,

        @Min(1)
        @Max(65535)
        Integer port,

        @Size(max = 2048)
        String endpoint,

        @Min(1)
        @Max(86400)
        Integer intervalSeconds,

        @Min(100)
        @Max(60000)
        Integer timeoutMs,

        @Min(1)
        @Max(100)
        Integer failureThreshold,

        Boolean enabled

) {
}
