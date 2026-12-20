
package com.netwatch.notification.service;

import com.netwatch.notification.dto.NotificationHistoryResponse;
import com.netwatch.notification.enums.NotificationChannel;
import com.netwatch.notification.enums.NotificationEventType;
import com.netwatch.notification.enums.NotificationStatus;
import com.netwatch.notification.repository.NotificationRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.time.Instant;

@Service
@Transactional(readOnly = true)
public class NotificationHistoryService {

    private final NotificationRepository repository;

    public NotificationHistoryService(
            NotificationRepository repository) {

        this.repository = repository;
    }

    public NotificationHistoryResponse findById(
            Long id) {

        return repository.findById(id)

                .map(NotificationHistoryResponse::from)

                .orElseThrow(
                        () -> new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Notification not found: " + id
                        )
                );
    }

    public List<NotificationHistoryResponse> findAll(
            Long incidentId,
            Long settingId,
            NotificationChannel channel,
            NotificationStatus status,
            NotificationEventType eventType,
            int limit,
            int offset) {
        return findAll(incidentId, settingId, channel, status, eventType, limit, offset, null, null);
    }

    public List<NotificationHistoryResponse> findAll(
            Long incidentId,
            Long settingId,
            NotificationChannel channel,
            NotificationStatus status,
            NotificationEventType eventType,
            int limit,
            int offset, Instant from, Instant to) {

        if (limit < 1 || limit > 500 || offset < 0
                || (from != null && to != null && !from.isBefore(to))) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid period or pagination"
            );
        }

        return repository.findAll(
                        incidentId,
                        settingId,
                        channel,
                        status,
                        eventType,
                        limit,
                        offset, from, to
                )

                .stream()

                .map(NotificationHistoryResponse::from)

                .toList();
    }
}
