
package com.netwatch.snmp.controller;

import com.netwatch.snmp.entity.Metric;
import com.netwatch.snmp.metrics.SnmpTrafficCollector;
import com.netwatch.snmp.service.TrafficCollectionService;

import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/devices/{deviceId}")
public class MetricController {

    private final TrafficCollectionService service;

    public MetricController(
            TrafficCollectionService service) {

        this.service = service;
    }

    @PostMapping("/metrics/collect")
    public SnmpTrafficCollector.CollectionResult collect(
            @PathVariable("deviceId") Long deviceId,
            @RequestParam("checkId") Long checkId) {

        return service.collect(
                deviceId,
                checkId
        );
    }

    @GetMapping("/interfaces/{interfaceId}/metrics")
    public List<Metric> findRecent(
            @PathVariable("deviceId") Long deviceId,
            @PathVariable("interfaceId") Long interfaceId,
            @RequestParam(
                    name = "limit",
                    defaultValue = "100"
            ) int limit) {

        return service.findRecent(
                deviceId,
                interfaceId,
                limit
        );
    }
}
