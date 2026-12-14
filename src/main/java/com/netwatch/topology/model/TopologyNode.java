
package com.netwatch.topology.model;

import com.netwatch.device.DeviceType;

public record TopologyNode(

        Long id,

        String name,

        String host,

        DeviceType deviceType,

        boolean enabled

) { }
