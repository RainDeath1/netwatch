package com.netwatch.history;

import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.netwatch.history.HistoryData.*;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HistoryService {
    private final HistoryRepository repository;

    public HistoryService(HistoryRepository repository) {
        this.repository = repository;
    }

    private OffsetDateTime time(String value) {
        if (value == null || value.isBlank()) return null;
        try { return OffsetDateTime.parse(value); }
        catch (java.time.format.DateTimeParseException e) { throw bad("Invalid date-time; use ISO-8601 with offset"); }
    }
    private ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
    private void range(OffsetDateTime from, OffsetDateTime to) {
        if (from != null && to != null && !from.isBefore(to)) throw bad("from must be before to");
    }
    private void device(long id, Long interfaceId) {
        if (id <= 0 || (interfaceId != null && interfaceId <= 0)) throw bad("Invalid identifier");
        if (!repository.deviceExists(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Device not found");
        }
        if (interfaceId != null && !repository.interfaceExists(id, interfaceId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Interface not found for device");
        }
    }

    public List<String> metricNames(long deviceId, Long interfaceId) {
        device(deviceId, interfaceId);
        return repository.metricNames(deviceId, interfaceId);
    }

    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public MetricHistory metrics(long deviceId, Long interfaceId, String name, String fromText, String toText) {
        OffsetDateTime from = time(fromText);
        OffsetDateTime to = time(toText);
        range(from, to);
        if (from == null || to == null || name.isBlank() || name.length() > 255) {
            throw bad("Metric name and date range are required");
        }
        device(deviceId, interfaceId);
        long seconds = Math.max(1, Duration.between(from, to).getSeconds() + 1);
        long step = Math.max(1, (long) Math.ceil(seconds / 600.0));
        var samples = repository.samples(deviceId, interfaceId, name, from, to, step);
        var buckets = samples.buckets();
        long total = buckets.stream().mapToLong(Bucket::count).sum();
        var min = buckets.stream().map(Bucket::min).min(BigDecimal::compareTo).orElse(null);
        var max = buckets.stream().map(Bucket::max).max(BigDecimal::compareTo).orElse(null);
        // Weight by observations, since the buckets can contain different numbers of samples.
        var average = total == 0 ? null : buckets.stream()
                .map(b -> b.average().multiply(BigDecimal.valueOf(b.count())))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(total), MathContext.DECIMAL64);
        return new MetricHistory(name, samples.unit(), from, to, step, total, min, max,
                average, samples.latest(), buckets);
    }

    public IncidentHistory incidents(String fromText, String toText, Long deviceId,
                                     String status, String severity, int limit, int offset) {
        OffsetDateTime from = time(fromText);
        OffsetDateTime to = time(toText);
        range(from, to);
        if (limit < 1 || limit > 500 || offset < 0 || (deviceId != null && deviceId <= 0)) {
            throw bad("Invalid pagination or device");
        }
        if (status != null && !Set.of("OPEN", "RESOLVED").contains(status)) {
            throw bad("Invalid status");
        }
        if (severity != null && !Set.of("WARNING", "MINOR", "AVERAGE", "MAJOR", "CRITICAL").contains(severity)) {
            throw bad("Invalid severity");
        }
        var items = repository.incidents(from, to, deviceId, status, severity, limit + 1, offset);
        return new IncidentHistory(items.subList(0, Math.min(limit, items.size())), items.size() > limit, offset, limit);
    }
}
