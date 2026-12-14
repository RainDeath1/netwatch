package com.netwatch.topology.dto;

import com.netwatch.topology.enums.LinkStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record LinkUtilizationResponse(
        Long linkId,
        LinkStatus status,
        Endpoint source,
        Endpoint target,
        Instant generatedAt
) {

    public record Endpoint(
            Long deviceId,
            Long interfaceId,
            String interfaceName,
            BigDecimal inBps,
            BigDecimal outBps,
            BigDecimal inUtilization,
            BigDecimal outUtilization,
            Instant collectedAt,
            boolean fresh
    ) {
    }
}