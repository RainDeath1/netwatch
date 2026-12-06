
package com.netwatch.probe.model;

public record ProbeTarget(

        String host,
        Integer port,
        String endpoint,
        int timeoutMs

) {
}
