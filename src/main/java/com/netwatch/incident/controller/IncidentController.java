
package com.netwatch.incident.controller;

import com.netwatch.incident.dto.IncidentResponse;
import com.netwatch.incident.enums.IncidentSeverity;
import com.netwatch.incident.enums.IncidentStatus;
import com.netwatch.incident.service.IncidentQueryService;

import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/incidents")
public class IncidentController {

    private final IncidentQueryService incidentQueryService;

    public IncidentController(
            IncidentQueryService incidentQueryService) {

        this.incidentQueryService = incidentQueryService;
    }

    @GetMapping
    public List<IncidentResponse> findAll(

            @RequestParam(required = false)
            IncidentStatus status,

            @RequestParam(required = false)
            IncidentSeverity severity,

            @RequestParam(required = false)
            Long deviceId,

            @RequestParam(required = false)
            Long checkId,

            @RequestParam(required = false)
            Long triggerId,

            @RequestParam(required = false)
            String sourceType,

            @RequestParam(defaultValue = "100")
            int limit,

            @RequestParam(defaultValue = "0")
            int offset) {

        return incidentQueryService.findAll(
                status,
                severity,
                deviceId,
                checkId,
                triggerId,
                sourceType,
                limit,
                offset
        );
    }

    @GetMapping("/{id}")
    public IncidentResponse findById(
            @PathVariable Long id) {

        return incidentQueryService.findById(id);
    }
}
