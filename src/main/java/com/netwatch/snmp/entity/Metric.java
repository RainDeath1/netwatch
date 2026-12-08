
package com.netwatch.snmp.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "metrics")
public class Metric {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_id", nullable = false)
    private Long deviceId;

    @Column(name = "interface_id")
    private Long interfaceId;

    @Column(name = "metric_name",
            nullable = false, length = 100)
    private String metricName;

    @Column(name = "metric_value",
            nullable = false,
            precision = 30,
            scale = 6)
    private BigDecimal metricValue;

    @Column(length = 30)
    private String unit;

    @Column(name = "collected_at", nullable = false)
    private Instant collectedAt;

    protected Metric() {
    }

    public Metric(
            Long deviceId,
            Long interfaceId,
            String metricName,
            BigDecimal metricValue,
            String unit,
            Instant collectedAt) {

        this.deviceId = deviceId;
        this.interfaceId = interfaceId;
        this.metricName = metricName;
        this.metricValue = metricValue;
        this.unit = unit;
        this.collectedAt = collectedAt;
    }

    public Long getId() {
        return id;
    }

    public Long getDeviceId() {
        return deviceId;
    }

    public Long getInterfaceId() {
        return interfaceId;
    }

    public String getMetricName() {
        return metricName;
    }

    public BigDecimal getMetricValue() {
        return metricValue;
    }

    public String getUnit() {
        return unit;
    }

    public Instant getCollectedAt() {
        return collectedAt;
    }
}
