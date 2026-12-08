
package com.netwatch.snmp.dto;

import com.netwatch.snmp.enums.SnmpVersion;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record SnmpProfileRequest(

        @NotNull(message = "SNMP version is required")
        SnmpVersion version,

        @NotBlank(message = "Credential key is required")
        @Pattern(
                regexp = "^[A-Z][A-Z0-9_]{0,47}$",
                message = "Invalid credential key"
        )
        String credentialKey,

        @NotNull(message = "Enabled flag is required")
        Boolean enabled

) {
}
