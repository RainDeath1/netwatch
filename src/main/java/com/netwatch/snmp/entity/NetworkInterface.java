
package com.netwatch.snmp.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "network_interfaces")
public class NetworkInterface {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_id", nullable = false)
    private Long deviceId;

    @Column(name = "interface_index", nullable = false)
    private Integer interfaceIndex;

    @Column(nullable = false, length = 255)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "mac_address", length = 32)
    private String macAddress;

    @Column(name = "speed_bps")
    private Long speedBps;

    @Column(name = "admin_status",
            nullable = false, length = 20)
    private String adminStatus;

    @Column(name = "oper_status",
            nullable = false, length = 20)
    private String operStatus;

    @Column(name = "last_polled_at")
    private Instant lastPolledAt;

    @Column(name = "created_at",
            nullable = false,
            insertable = false,
            updatable = false)
    private Instant createdAt;

    protected NetworkInterface() {
    }

    public Long getId() {
        return id;
    }

    public Long getDeviceId() {
        return deviceId;
    }

    public Integer getInterfaceIndex() {
        return interfaceIndex;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getMacAddress() {
        return macAddress;
    }

    public Long getSpeedBps() {
        return speedBps;
    }

    public String getAdminStatus() {
        return adminStatus;
    }

    public String getOperStatus() {
        return operStatus;
    }

    public Instant getLastPolledAt() {
        return lastPolledAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
