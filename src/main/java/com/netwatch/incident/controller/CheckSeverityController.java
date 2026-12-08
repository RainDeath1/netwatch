
package com.netwatch.incident.controller;

import com.netwatch.incident.enums.IncidentSeverity;
import com.netwatch.incident.service.IncidentService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/checks/{id}/severity")
public class CheckSeverityController {

    private final IncidentService incidentService;

    public CheckSeverityController(
            IncidentService incidentService) {

        this.incidentService = incidentService;
    }

    @GetMapping
    public Map<String, IncidentSeverity> getSeverity(
            @PathVariable Long id) {

        return Map.of(
                "severity",
                incidentService.getSeverity(id)
        );
    }

    @PutMapping
    public ResponseEntity<Void> updateSeverity(
            @PathVariable Long id,
            @RequestParam IncidentSeverity severity) {

        incidentService.updateSeverity(
                id,
                severity
        );

        return ResponseEntity.noContent().build();
    }
}
