
package com.netwatch.notification.controller;

import com.netwatch.notification.dto.NotificationSettingRequest;
import com.netwatch.notification.entity.NotificationSetting;
import com.netwatch.notification.service.NotificationSettingService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/notifications/settings")
public class NotificationSettingController {

    private final NotificationSettingService service;

    public NotificationSettingController(
            NotificationSettingService service) {

        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public NotificationSetting create(

            @Valid
            @RequestBody
            NotificationSettingRequest request) {

        return service.create(request);
    }

    @GetMapping
    public List<NotificationSetting> findAll(

            @RequestParam(
                    name = "enabled",
                    required = false
            )
            Boolean enabled,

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
                enabled,
                limit,
                offset
        );
    }

    @GetMapping("/{id}")
    public NotificationSetting findById(

            @PathVariable("id")
            Long id) {

        return service.findById(id);
    }

    @PutMapping("/{id}")
    public NotificationSetting update(

            @PathVariable("id")
            Long id,

            @Valid
            @RequestBody
            NotificationSettingRequest request) {

        return service.update(
                id,
                request
        );
    }

    @PutMapping("/{id}/enabled")
    public NotificationSetting setEnabled(

            @PathVariable("id")
            Long id,

            @RequestParam("enabled")
            boolean enabled) {

        return service.setEnabled(
                id,
                enabled
        );
    }
}
