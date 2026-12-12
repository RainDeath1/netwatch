
package com.netwatch.snmp.integration;

import com.netwatch.snmp.entity.Metric;
import com.netwatch.snmp.model.DiscoveredInterface;
import com.netwatch.snmp.repository.MetricRepository;
import com.netwatch.snmp.service.NetworkInterfaceService;
import com.netwatch.snmp.service.TrafficMetricService;
import com.netwatch.snmp.service.TrafficMetricService.TrafficSample;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static com.netwatch.snmp.service.TrafficMetricService.*;

@SpringBootTest
@Testcontainers
@Transactional
class TrafficMetricIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_metrics_test")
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

        registry.add(
                "netwatch.scheduler.enabled",
                () -> false
        );
    }

    private static final Instant START =
            Instant.parse("2026-12-08T10:00:00Z");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private NetworkInterfaceService interfaceService;

    @Autowired
    private TrafficMetricService metricService;

    @Autowired
    private MetricRepository repository;

    private Long deviceId;
    private Long interfaceId;

    @BeforeEach
    void setUp() {

        deviceId = jdbcTemplate.queryForObject(
                """
                INSERT INTO devices (
                    name,
                    host,
                    device_type,
                    enabled
                )
                VALUES (?, ?, 'SERVER', TRUE)
                RETURNING id
                """,
                Long.class,
                "Traffic Test Server",
                "127.0.0.1"
        );

        interfaceService.saveDiscovered(
                deviceId,
                List.of(
                        new DiscoveredInterface(
                                2,
                                "eth0",
                                "Test interface",
                                null,
                                10_000_000_000L,
                                "UP",
                                "UP"
                        )
                )
        );

        interfaceId = interfaceService
                .findByDeviceId(deviceId)
                .getFirst()
                .getId();
    }

    @Test
    void shouldSaveInitialCountersWithoutRate() {

        int saved = save(
                START,
                10000,
                "100000",
                "50000",
                "0"
        );

        assertEquals(4, saved);
        assertEquals(4L, repository.countByDeviceId(deviceId));

        assertValue(IN_OCTETS, "100000");
        assertValue(OUT_OCTETS, "50000");

        assertMissing(IN_BPS);
        assertMissing(OUT_BPS);
    }

    @Test
    void shouldSaveCalculatedTrafficRates() {

        save(
                START,
                10000,
                "100000",
                "50000",
                "0"
        );

        int saved = save(
                START.plusSeconds(10),
                11000,
                "150000",
                "75000",
                "0"
        );

        assertEquals(6, saved);

        assertEquals(
                10L,
                repository.countByInterfaceId(interfaceId)
        );

        assertValue(IN_BPS, "40000");
        assertValue(OUT_BPS, "20000");

        assertValue(IN_OCTETS, "150000");
        assertValue(OUT_OCTETS, "75000");
    }

    @Test
    void shouldSkipRateAfterAgentRestart() {

        save(
                START,
                10000,
                "100000",
                "50000",
                "0"
        );

        int saved = save(
                START.plusSeconds(10),
                100,
                "150000",
                "75000",
                "0"
        );

        assertEquals(4, saved);

        assertMissing(IN_BPS);
        assertMissing(OUT_BPS);
    }

    @Test
    void shouldSkipRateAfterCounterDiscontinuity() {

        save(
                START,
                10000,
                "100000",
                "50000",
                "0"
        );

        int saved = save(
                START.plusSeconds(10),
                11000,
                "150000",
                "75000",
                "10500"
        );

        assertEquals(4, saved);

        assertMissing(IN_BPS);
        assertMissing(OUT_BPS);
    }

    @Test
    void shouldSkipRateWithoutDiscontinuityMarker() {

        save(
                START,
                10000,
                "100000",
                "50000",
                "0"
        );

        int saved = save(
                START.plusSeconds(10),
                11000,
                "150000",
                "75000",
                null
        );

        assertEquals(3, saved);

        assertMissing(IN_BPS);
        assertMissing(OUT_BPS);
    }

    @Test
    void shouldStoreMaximumUnsignedCounter64() {

        String maximum =
                "18446744073709551615";

        int saved = save(
                START,
                10000,
                maximum,
                maximum,
                "0"
        );

        assertEquals(4, saved);

        assertValue(IN_OCTETS, maximum);
        assertValue(OUT_OCTETS, maximum);
    }


    @Test
    void shouldSaveExtendedMetricsAndUtilization() {

        TrafficSample first = new TrafficSample(
                interfaceId,
                new BigDecimal("100000"),
                new BigDecimal("50000"),
                BigDecimal.ZERO,
                1_000_000L,
                new BigDecimal("10"),
                new BigDecimal("2"),
                new BigDecimal("5"),
                new BigDecimal("1")
        );

        int firstSaved = metricService.saveSamples(
                deviceId,
                START,
                10000,
                List.of(first)
        );

        assertEquals(8, firstSaved);

        TrafficSample second = new TrafficSample(
                interfaceId,
                new BigDecimal("150000"),
                new BigDecimal("75000"),
                BigDecimal.ZERO,
                1_000_000L,
                new BigDecimal("15"),
                new BigDecimal("3"),
                new BigDecimal("7"),
                new BigDecimal("2")
        );

        int secondSaved = metricService.saveSamples(
                deviceId,
                START.plusSeconds(10),
                11000,
                List.of(second)
        );

        assertEquals(12, secondSaved);

        assertValue(IN_ERRORS, "15");
        assertValue(OUT_ERRORS, "3");

        assertValue(IN_DISCARDS, "7");
        assertValue(OUT_DISCARDS, "2");

        assertValue(IN_BPS, "40000");
        assertValue(OUT_BPS, "20000");

        assertValue(IN_UTILIZATION, "4");
        assertValue(OUT_UTILIZATION, "2");

        assertEquals(
                20L,
                repository.countByInterfaceId(interfaceId)
        );
    }


    private int save(
            Instant collectedAt,
            long uptime,
            String incoming,
            String outgoing,
            String discontinuity) {

        TrafficSample sample = new TrafficSample(
                interfaceId,
                new BigDecimal(incoming),
                new BigDecimal(outgoing),
                discontinuity == null
                        ? null
                        : new BigDecimal(discontinuity)
        );

        return metricService.saveSamples(
                deviceId,
                collectedAt,
                uptime,
                List.of(sample)
        );
    }

    private void assertValue(
            String metricName,
            String expected) {

        Metric metric = repository
                .findFirstByDeviceIdAndInterfaceIdAndMetricNameOrderByCollectedAtDescIdDesc(
                        deviceId,
                        interfaceId,
                        metricName
                ).orElseThrow();

        assertEquals(
                0,
                new BigDecimal(expected).compareTo(
                        metric.getMetricValue()
                )
        );
    }

    private void assertMissing(String metricName) {

        assertTrue(
                repository
                        .findFirstByDeviceIdAndInterfaceIdAndMetricNameOrderByCollectedAtDescIdDesc(
                                deviceId,
                                interfaceId,
                                metricName
                        ).isEmpty()
        );
    }
}
