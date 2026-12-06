
package com.netwatch.probe.model;

import com.netwatch.monitoring.enums.CheckStatus;

public record ProbeResult(

        CheckStatus status,
        Long durationMs,
        String errorMessage

) {

    public static ProbeResult up(long durationMs) {
        return new ProbeResult(
                CheckStatus.UP,
                durationMs,
                null
        );
    }

    public static ProbeResult down(String message) {
        return new ProbeResult(
                CheckStatus.DOWN,
                null,
                message
        );
    }

    public static ProbeResult unknown(String message) {
        return new ProbeResult(
                CheckStatus.UNKNOWN,
                null,
                message
        );
    }
}
