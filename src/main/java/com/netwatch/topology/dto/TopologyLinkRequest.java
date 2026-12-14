
package com.netwatch.topology.dto;

import jakarta.validation.constraints.*;

public record TopologyLinkRequest(

        @NotBlank
        @Size(max = 100)
        String name,

        @NotBlank
        @Pattern(regexp = "ETHERNET|FIBER")
        String linkType,

        @NotNull
        @Positive
        Long sourceDeviceId,

        @NotNull
        @Positive
        Long targetDeviceId,

        @NotNull
        @Positive
        Long sourceInterfaceId,

        @NotNull
        @Positive
        Long targetInterfaceId

) { }
