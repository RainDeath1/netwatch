
package com.netwatch.topology.controller;

import com.netwatch.topology.service.LldpDiscoveryService;
import com.netwatch.topology.service
        .LldpDiscoveryService.DiscoveryResponse;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/topology/discovery")
public class LldpDiscoveryController {

    private final LldpDiscoveryService service;

    public LldpDiscoveryController(
            LldpDiscoveryService service) {

        this.service = service;
    }

    @PostMapping("/lldp")
    public DiscoveryResponse discover(

            @RequestParam("sourceCheckId")
            Long sourceCheckId,

            @RequestParam("targetCheckId")
            Long targetCheckId,

            @RequestParam("linkType")
            String linkType,

            @RequestParam(
                    name = "persist",
                    defaultValue = "false"
            )
            boolean persist) {

        return service.discover(
                sourceCheckId,
                targetCheckId,
                linkType,
                persist
        );
    }
}
