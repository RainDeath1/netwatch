
package com.netwatch.device.dto;

import com.netwatch.device.DeviceType;

import java.time.Instant;

public record DeviceResponse(
        Long id,
        String name,
        String host,
        DeviceType deviceType,
        String description,
        String location,
        boolean enabled,
        Instant createdAt,
        Instant updatedAt
) {
}
