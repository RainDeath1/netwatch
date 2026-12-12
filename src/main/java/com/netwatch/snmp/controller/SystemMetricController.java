
package com.netwatch.snmp.controller;

import com.netwatch.snmp.entity.Metric;
import com.netwatch.snmp.metrics.SnmpSystemMetricsCollector;
import com.netwatch.snmp.service.SystemMetricsCollectionService;

import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/devices/{deviceId}/system-metrics")
public class SystemMetricController {

    private final SystemMetricsCollectionService service;

    public SystemMetricController(
            SystemMetricsCollectionService service) {

        this.service = service;
    }

    @PostMapping("/collect")
    public SnmpSystemMetricsCollector.CollectionResult collect(
            @PathVariable("deviceId") Long deviceId,
            @RequestParam("checkId") Long checkId) {

        return service.collect(
                deviceId,
                checkId
        );
    }

    @GetMapping
    public List<Metric> findRecent(
            @PathVariable("deviceId") Long deviceId,
            @RequestParam(
                    name = "limit",
                    defaultValue = "100"
            ) int limit) {

        return service.findRecent(
                deviceId,
                limit
        );
    }
}
