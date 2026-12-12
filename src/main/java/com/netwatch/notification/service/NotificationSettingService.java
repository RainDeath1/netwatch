
package com.netwatch.notification.service;

import com.netwatch.notification.dto.NotificationSettingRequest;
import com.netwatch.notification.entity.NotificationSetting;
import com.netwatch.notification.enums.NotificationChannel;
import com.netwatch.notification.repository.NotificationSettingRepository;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Objects;

@Service
@Transactional(readOnly = true)
public class NotificationSettingService {

    private final NotificationSettingRepository repository;

    public NotificationSettingService(
            NotificationSettingRepository repository) {

        this.repository = repository;
    }

    @Transactional
    public NotificationSetting create(
            NotificationSettingRequest request) {

        validateRecipient(
                request.channel(),
                request.recipient()
        );

        return repository.create(request);
    }

    public NotificationSetting findById(Long id) {

        return repository.findById(id)
                .orElseThrow(() -> notFound(id));
    }

    public List<NotificationSetting> findAll(
            Boolean enabled,
            int limit,
            int offset) {

        if (limit < 1 || limit > 500 || offset < 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid pagination parameters"
            );
        }

        return repository.findAll(
                enabled,
                limit,
                offset
        );
    }

    @Transactional
    public NotificationSetting update(
            Long id,
            NotificationSettingRequest request) {

        NotificationSetting current = findById(id);

        if (current.channel() != request.channel()

                || !Objects.equals(
                current.recipient(),
                request.recipient().trim()
        )) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Notification channel and recipient cannot be changed"
            );
        }

        return repository.update(id, request)
                .orElseThrow(() -> notFound(id));
    }

    @Transactional
    public NotificationSetting setEnabled(
            Long id,
            boolean enabled) {

        return repository.setEnabled(id, enabled)
                .orElseThrow(() -> notFound(id));
    }

    private void validateRecipient(
            NotificationChannel channel,
            String recipient) {

        String value = recipient.trim();

        switch (channel) {

            case EMAIL -> validateEmail(value);

            case TELEGRAM -> validateTelegramChatId(value);
        }
    }

    private void validateEmail(String value) {

        try {

            InternetAddress address =
                    new InternetAddress(value, true);

            address.validate();

            if (address.isGroup()

                    || address.getPersonal() != null

                    || !value.equals(address.getAddress())

                    || value.chars()
                    .anyMatch(Character::isWhitespace)) {

                throw new AddressException(
                        "Single email address required"
                );
            }

        } catch (AddressException exception) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid email recipient"
            );
        }
    }

    private void validateTelegramChatId(String value) {

        if (!value.matches("-?[1-9][0-9]{0,18}")) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid Telegram chat ID"
            );
        }

        try {

            Long.parseLong(value);

        } catch (NumberFormatException exception) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid Telegram chat ID"
            );
        }
    }

    private ResponseStatusException notFound(Long id) {

        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Notification setting not found: " + id
        );
    }
}
