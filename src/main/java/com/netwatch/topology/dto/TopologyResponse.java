
package com.netwatch.topology.dto;

import com.netwatch.topology.model.TopologyNode;
import com.netwatch.topology.model.TopologyLink;

import java.time.Instant;
import java.util.List;

public record TopologyResponse(

        List<TopologyNode> nodes,

        List<TopologyLink> links,

        Instant generatedAt

) { }
