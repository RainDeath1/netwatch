
package com.netwatch.snmp.integration;

import com.netwatch.device.Device;
import com.netwatch.device.DeviceRepository;
import com.netwatch.device.DeviceType;
import com.netwatch.snmp.entity.Metric;
import com.netwatch.snmp.repository.MetricRepository;
import com.netwatch.snmp.service.SystemMetricService;
import com.netwatch.snmp.service.SystemMetricService.SystemSample;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static com.netwatch.snmp.service.SystemMetricService.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "netwatch.scheduler.enabled=false",
        "netwatch.metrics.scheduler.enabled=false",
        "netwatch.discovery.scheduler.enabled=false",
        "netwatch.system-metrics.scheduler.enabled=false"
})
@Testcontainers
@Transactional
class SystemMetricIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_system_test")
                    .withUsername("test")
                    .withPassword("test");

    @DynamicPropertySource
    static void configureDatabase(
            DynamicPropertyRegistry registry) {

        registry.add(
                "spring.datasource.url",
                postgres::getJdbcUrl
        );

        registry.add(
                "spring.datasource.username",
                postgres::getUsername
        );

        registry.add(
                "spring.datasource.password",
                postgres::getPassword
        );
    }

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private MetricRepository metricRepository;

    @Autowired
    private SystemMetricService metricService;

    private Long deviceId;

    private static final Instant START =
            Instant.parse("2026-01-01T00:00:00Z");

    @BeforeEach
    void setUp() {

        deviceId = createDevice(
                "System Test Server",
                "192.168.56.10"
        );
    }

    @Test
    void shouldSaveSystemMetricsWithoutInterface() {

        int saved = metricService.saveSamples(
                deviceId,
                START,
                List.of(
                        new SystemSample(
                                CPU_UTILIZATION,
                                new BigDecimal("40"),
                                "%"
                        ),
                        new SystemSample(
                                MEMORY_UTILIZATION,
                                new BigDecimal("25"),
                                "%"
                        ),
                        new SystemSample(
                                SYSTEM_UPTIME,
                                new BigDecimal("300"),
                                "seconds"
                        )
                )
        );

        assertEquals(3, saved);

        List<Metric> metrics =
                metricRepository
                        .findAllByDeviceIdAndInterfaceIdIsNullOrderByCollectedAtDescIdDesc(
                                deviceId,
                                PageRequest.of(0, 100)
                        );

        assertEquals(3, metrics.size());

        assertTrue(metrics.stream().allMatch(
                metric -> metric.getInterfaceId() == null
        ));

        Metric cpu = metrics.stream()
                .filter(metric ->
                        CPU_UTILIZATION.equals(
                                metric.getMetricName()
                        )
                )
                .findFirst()
                .orElseThrow();

        assertEquals(
                0,
                new BigDecimal("40").compareTo(
                        cpu.getMetricValue()
                )
        );

        assertEquals("%", cpu.getUnit());
        assertEquals(START, cpu.getCollectedAt());
    }

    @Test
    void shouldReturnLatestMetricsForRequestedDevice() {

        Long anotherDevice = createDevice(
                "Another Test Server",
                "192.168.56.20"
        );

        saveCpu(deviceId, START, "10");

        saveCpu(
                deviceId,
                START.plusSeconds(60),
                "20"
        );

        saveCpu(
                anotherDevice,
                START.plusSeconds(120),
                "99"
        );

        List<Metric> metrics =
                metricRepository
                        .findAllByDeviceIdAndInterfaceIdIsNullOrderByCollectedAtDescIdDesc(
                                deviceId,
                                PageRequest.of(0, 1)
                        );

        assertEquals(1, metrics.size());

        assertEquals(
                0,
                new BigDecimal("20").compareTo(
                        metrics.getFirst().getMetricValue()
                )
        );

        assertEquals(
                START.plusSeconds(60),
                metrics.getFirst().getCollectedAt()
        );
    }

    private void saveCpu(
            Long id,
            Instant time,
            String value) {

        metricService.saveSamples(
                id,
                time,
                List.of(
                        new SystemSample(
                                CPU_UTILIZATION,
                                new BigDecimal(value),
                                "%"
                        )
                )
        );
    }

    private Long createDevice(
            String name,
            String host) {

        Device device = new Device();

        device.setName(name);
        device.setHost(host);
        device.setDeviceType(DeviceType.SERVER);
        device.setEnabled(true);

        return deviceRepository
                .saveAndFlush(device)
                .getId();
    }
}
