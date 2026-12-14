
package com.netwatch.topology.model;

import com.netwatch.topology.enums.LinkStatus;

import java.time.Instant;

public record TopologyLink(

        Long id,

        String name,

        String linkType,

        Long sourceDeviceId,

        Long targetDeviceId,

        Long sourceInterfaceId,

        Long targetInterfaceId,

        String sourceInterfaceName,

        String targetInterfaceName,

        String sourceAdminStatus,

        String sourceOperStatus,

        String targetAdminStatus,

        String targetOperStatus,

        Instant sourceLastPolledAt,

        Instant targetLastPolledAt,

        Instant createdAt,

        boolean sourceDeviceEnabled,

        boolean targetDeviceEnabled,

        LinkStatus status

) {

    public TopologyLink withStatus(LinkStatus newStatus) {

        return new TopologyLink(

                id,
                name,
                linkType,

                sourceDeviceId,
                targetDeviceId,

                sourceInterfaceId,
                targetInterfaceId,

                sourceInterfaceName,
                targetInterfaceName,

                sourceAdminStatus,
                sourceOperStatus,

                targetAdminStatus,
                targetOperStatus,

                sourceLastPolledAt,
                targetLastPolledAt,

                createdAt,

                sourceDeviceEnabled,
                targetDeviceEnabled,

                newStatus
        );
    }
}
