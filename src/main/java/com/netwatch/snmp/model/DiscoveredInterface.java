package com.netwatch.snmp.model;

public record DiscoveredInterface(

        int interfaceIndex,
        String name,
        String description,
        String macAddress,
        Long speedBps,
        String adminStatus,
        String operStatus

) {
}