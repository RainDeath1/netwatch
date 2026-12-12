
package com.netwatch.notification.controller;

import com.netwatch.notification.dto.NotificationHistoryResponse;
import com.netwatch.notification.enums.NotificationChannel;
import com.netwatch.notification.enums.NotificationEventType;
import com.netwatch.notification.enums.NotificationStatus;
import com.netwatch.notification.service.NotificationHistoryService;

import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/notifications/history")
public class NotificationHistoryController {

    private final NotificationHistoryService service;

    public NotificationHistoryController(
            NotificationHistoryService service) {

        this.service = service;
    }

    @GetMapping
    public List<NotificationHistoryResponse> findAll(

            @RequestParam(
                    name = "incidentId",
                    required = false
            )
            Long incidentId,

            @RequestParam(
                    name = "settingId",
                    required = false
            )
            Long settingId,

            @RequestParam(
                    name = "channel",
                    required = false
            )
            NotificationChannel channel,

            @RequestParam(
                    name = "status",
                    required = false
            )
            NotificationStatus status,

            @RequestParam(
                    name = "eventType",
                    required = false
            )
            NotificationEventType eventType,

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
                incidentId,
                settingId,
                channel,
                status,
                eventType,
                limit,
                offset
        );
    }

    @GetMapping("/{id}")
    public NotificationHistoryResponse findById(

            @PathVariable("id")
            Long id) {

        return service.findById(id);
    }
}
