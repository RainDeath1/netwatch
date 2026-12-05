
package com.netwatch.device.dto;

import com.netwatch.device.DeviceType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record DeviceRequest(

        @NotBlank(message = "Device name is required")
        @Size(max = 100)
        String name,

        @NotBlank(message = "Host is required")
        @Size(max = 255)
        String host,

        @NotNull(message = "Device type is required")
        DeviceType deviceType,

        String description,

        @Size(max = 255)
        String location,

        Boolean enabled
) {
}
