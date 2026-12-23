package com.netwatch.web.controller;

import com.netwatch.history.HistoryData.*;
import com.netwatch.history.HistoryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Read-only historical queries; existing collection and incident APIs are unchanged. */
@RestController
public class HistoryApiController {
    private final HistoryService service;

    public HistoryApiController(HistoryService service) {
        this.service = service;
    }

    @GetMapping("/api/devices/{deviceId}/history/metric-names")
    public List<String> metricNames(@PathVariable("deviceId") long deviceId,
                                    @RequestParam(name="interfaceId",required=false) Long interfaceId) {
        return service.metricNames(deviceId, interfaceId);
    }

    @GetMapping("/api/devices/{deviceId}/history/metrics")
    public MetricHistory metrics(@PathVariable("deviceId") long deviceId,
                                 @RequestParam(name="interfaceId",required=false) Long interfaceId,
                                 @RequestParam("metricName") String name,
                                 @RequestParam("from") String fromText,
                                 @RequestParam("to") String toText) {
        return service.metrics(deviceId, interfaceId, name, fromText, toText);
    }

    @GetMapping("/api/incidents/history")
    public IncidentHistory incidents(@RequestParam(name="from",required=false) String fromText,
                                     @RequestParam(name="to",required=false) String toText,
                                     @RequestParam(name="deviceId",required=false) Long deviceId,
                                     @RequestParam(name="status",required=false) String status,
                                     @RequestParam(name="severity",required=false) String severity,
                                     @RequestParam(name="limit",defaultValue="50") int limit,
                                     @RequestParam(name="offset",defaultValue="0") int offset) {
        return service.incidents(fromText, toText, deviceId, status, severity, limit, offset);
    }
}
