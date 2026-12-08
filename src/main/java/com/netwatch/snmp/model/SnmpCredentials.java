package com.netwatch.snmp.model;

import com.netwatch.snmp.enums.SnmpVersion;

public record SnmpCredentials(

        SnmpVersion version,
        String community,
        String username,
        String authPassword,
        String privPassword

) {

    @Override
    public String toString() {

        return "SnmpCredentials[version="
                + version
                + ", credentials=REDACTED]";
    }
}