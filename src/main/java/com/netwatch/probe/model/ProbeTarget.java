package com.netwatch.probe.model;

public record ProbeTarget(

        String host,
        Integer port,
        String endpoint,
        int timeoutMs,
        Long deviceId

) {

    public ProbeTarget(
            String host,
            Integer port,
            String endpoint,
            int timeoutMs) {

        this(
                host,
                port,
                endpoint,
                timeoutMs,
                null
        );
    }
}