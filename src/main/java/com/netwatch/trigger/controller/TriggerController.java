
package com.netwatch.trigger.controller;

import com.netwatch.trigger.dto.TriggerRequest;
import com.netwatch.trigger.entity.MetricTrigger;
import com.netwatch.trigger.service.TriggerService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/triggers")
public class TriggerController {

    private final TriggerService service;

    public TriggerController(
            TriggerService service) {

        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MetricTrigger create(
            @Valid @RequestBody TriggerRequest request) {

        return service.create(request);
    }

    @GetMapping
    public List<MetricTrigger> findAll(

            @RequestParam(
                    name = "deviceId",
                    required = false
            )
            Long deviceId,

            @RequestParam(
                    name = "limit",
                    defaultValue = "100"
            )
            int limit,

            @RequestParam(
                    name = "offset",
                    defaultValue = "0"
            )
            int offset) {

        return service.findAll(
                deviceId,
                limit,
                offset
        );
    }

    @GetMapping("/{id}")
    public MetricTrigger findById(
            @PathVariable("id") Long id) {

        return service.findById(id);
    }

    @PutMapping("/{id}")
    public MetricTrigger update(
            @PathVariable("id") Long id,
            @Valid @RequestBody TriggerRequest request) {

        return service.update(id, request);
    }

    @PutMapping("/{id}/enabled")
    public MetricTrigger setEnabled(
            @PathVariable("id") Long id,
            @RequestParam("enabled") boolean enabled) {

        return service.setEnabled(
                id,
                enabled
        );
    }
}
