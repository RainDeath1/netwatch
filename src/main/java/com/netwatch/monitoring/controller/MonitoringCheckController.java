
package com.netwatch.monitoring.controller;

import com.netwatch.monitoring.service.MonitoringCheckService;
import com.netwatch.monitoring.dto.MonitoringCheckRequest;
import com.netwatch.monitoring.dto.MonitoringCheckResponse;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/checks")
public class MonitoringCheckController {

    private final MonitoringCheckService checkService;

    public MonitoringCheckController(
            MonitoringCheckService checkService) {

        this.checkService = checkService;
    }

    @GetMapping
    public List<MonitoringCheckResponse> findAll(
            @RequestParam(required = false) Long deviceId) {

        return checkService.findAll(deviceId);
    }

    @GetMapping("/{id}")
    public MonitoringCheckResponse findById(
            @PathVariable Long id) {

        return checkService.findById(id);
    }

    @PostMapping
    public ResponseEntity<MonitoringCheckResponse> create(
            @Valid @RequestBody MonitoringCheckRequest request) {

        MonitoringCheckResponse response =
                checkService.create(request);

        return ResponseEntity
                .created(URI.create(
                        "/api/checks/" + response.id()
                ))
                .body(response);
    }

    @PutMapping("/{id}")
    public MonitoringCheckResponse update(
            @PathVariable Long id,
            @Valid @RequestBody MonitoringCheckRequest request) {

        return checkService.update(id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @PathVariable Long id) {

        checkService.delete(id);

        return ResponseEntity.noContent().build();
    }
}
