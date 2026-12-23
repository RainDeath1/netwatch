package com.netwatch.history;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public final class HistoryData {
    private HistoryData() {}

    public record Bucket(OffsetDateTime at, OffsetDateTime firstAt, OffsetDateTime lastAt,
                         BigDecimal min, BigDecimal max, BigDecimal average, long count) {}
    public record MetricHistory(String metricName, String unit, OffsetDateTime from, OffsetDateTime to,
                                long bucketSeconds, long sampleCount, BigDecimal min, BigDecimal max,
                                BigDecimal average, BigDecimal latest, List<Bucket> buckets) {}
    public record IncidentRow(long id, String title, String deviceName, Long deviceId, String sourceType,
                              String severity, String status, OffsetDateTime openedAt,
                              OffsetDateTime resolvedAt, long durationSeconds) {}
    public record IncidentHistory(List<IncidentRow> items, boolean hasNext, int offset, int limit) {}
}
