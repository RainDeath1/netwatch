
package com.netwatch.monitoring;

import com.netwatch.device.Device;
import com.netwatch.device.DeviceRepository;
import com.netwatch.device.DeviceType;

import com.netwatch.monitoring.entity.MonitoringCheck;
import com.netwatch.monitoring.enums.CheckStatus;
import com.netwatch.monitoring.model.CheckResult;
import com.netwatch.monitoring.enums.CheckType;
import com.netwatch.monitoring.repository.MonitoringCheckRepository;
import com.netwatch.monitoring.service.CheckResultService;
import com.netwatch.probe.executor.ProbeExecutor;
import com.netwatch.probe.model.ProbeResult;
import com.netwatch.probe.model.ProbeTarget;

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

import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Testcontainers
@Transactional
class CheckResultIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_result_test")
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
                "netwatch.probe.allowed-hosts",
                () -> "127.0.0.1/32"
        );
    }

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private MonitoringCheckRepository checkRepository;

    @Autowired
    private ProbeExecutor probeExecutor;

    @Autowired
    private CheckResultService resultService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldExecuteTcpAndSaveResult() throws Exception {

        try (ServerSocket server = new ServerSocket()) {

            server.bind(
                    new InetSocketAddress("127.0.0.1", 0)
            );

            int port = server.getLocalPort();

            Long checkId = createCheck(port);

            ProbeTarget target = new ProbeTarget(
                    "127.0.0.1",
                    port,
                    null,
                    3000
            );

            ProbeResult probeResult = probeExecutor.execute(
                    CheckType.TCP,
                    target
            );

            assertEquals(
                    CheckStatus.UP,
                    probeResult.status()
            );

            CheckResult saved = resultService.save(
                    checkId,
                    probeResult
            );

            assertNotNull(saved.id());
            assertNotNull(saved.checkedAt());
            assertNotNull(saved.responseTimeMs());

            assertEquals(checkId, saved.checkId());
            assertEquals(CheckStatus.UP, saved.status());

            String status = jdbcTemplate.queryForObject(
                    """
                    SELECT status
                    FROM check_results
                    WHERE id = ?
                    """,
                    String.class,
                    saved.id()
            );

            assertEquals("UP", status);
        }
    }

    @Test
    void shouldSaveDownResult() {

        Long checkId = createCheck(22);

        CheckResult saved = resultService.save(
                checkId,
                ProbeResult.down("Connection refused")
        );

        assertEquals(CheckStatus.DOWN, saved.status());
        assertNull(saved.responseTimeMs());

        assertEquals(
                "Connection refused",
                saved.errorMessage()
        );
    }

    @Test
    void shouldSaveUnknownResult() {

        Long checkId = createCheck(22);

        CheckResult saved = resultService.save(
                checkId,
                ProbeResult.unknown(
                        "Monitoring configuration error"
                )
        );

        assertEquals(CheckStatus.UNKNOWN, saved.status());
        assertNotNull(saved.id());

        assertEquals(
                "Monitoring configuration error",
                saved.errorMessage()
        );
    }

    @Test
    void shouldReturnUnknownForUnsupportedProbe() {

        ProbeExecutor emptyExecutor =
                new ProbeExecutor(List.of());

        ProbeResult result = emptyExecutor.execute(
                CheckType.TCP,
                new ProbeTarget(
                        "127.0.0.1",
                        22,
                        null,
                        3000
                )
        );

        assertEquals(CheckStatus.UNKNOWN, result.status());
    }

    private Long createCheck(int port) {

        Device device = new Device();

        device.setName("Local test server");
        device.setHost("127.0.0.1");
        device.setDeviceType(DeviceType.SERVER);
        device.setEnabled(true);

        deviceRepository.saveAndFlush(device);

        MonitoringCheck check = new MonitoringCheck();

        check.setDevice(device);
        check.setName("TCP test");
        check.setCheckType(CheckType.TCP);
        check.setPort(port);

        return checkRepository
                .saveAndFlush(check)
                .getId();
    }
}
