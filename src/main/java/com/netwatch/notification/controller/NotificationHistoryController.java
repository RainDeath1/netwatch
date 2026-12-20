
package com.netwatch.notification.controller;

import com.netwatch.notification.dto.NotificationHistoryResponse;
import com.netwatch.notification.enums.NotificationChannel;
import com.netwatch.notification.enums.NotificationEventType;
import com.netwatch.notification.enums.NotificationStatus;
import com.netwatch.notification.service.NotificationHistoryService;

import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.time.Instant;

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
            int offset,
            @RequestParam(name = "from", required = false) Instant from,
            @RequestParam(name = "to", required = false) Instant to) {

        if (from == null && to == null) {
            return findAll(incidentId, settingId, channel, status, eventType, limit, offset);
        }
        return service.findAll(
                incidentId,
                settingId,
                channel,
                status,
                eventType,
                limit,
                offset, from, to
        );
    }

    public List<NotificationHistoryResponse> findAll(
            Long incidentId, Long settingId, NotificationChannel channel,
            NotificationStatus status, NotificationEventType eventType, int limit, int offset) {
        return service.findAll(incidentId, settingId, channel, status, eventType, limit, offset);
    }

    @GetMapping("/{id}")
    public NotificationHistoryResponse findById(

            @PathVariable("id")
            Long id) {

        return service.findById(id);
    }
}
