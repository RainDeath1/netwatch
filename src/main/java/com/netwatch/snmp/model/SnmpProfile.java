package com.netwatch.snmp.model;

import com.netwatch.snmp.enums.SnmpVersion;

import java.time.Instant;

public record SnmpProfile(

        Long id,
        Long deviceId,
        SnmpVersion version,
        String credentialKey,
        boolean enabled,
        Instant createdAt,
        Instant updatedAt

) {
}