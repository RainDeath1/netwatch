
package com.netwatch.topology.integration;

import com.netwatch.device.DeviceType;
import com.netwatch.topology.model.TopologyNode;
import com.netwatch.topology.model.TopologyLink;
import com.netwatch.topology.repository.TopologyRepository;
import com.netwatch.topology.service.RcaService;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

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
import com.netwatch.topology.discovery
        .LldpTopologyDiscoveryService.ConfirmedLink;
import com.netwatch.topology.service.LldpLinkPersistenceService;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;


import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(
        properties = {
                "netwatch.scheduler.enabled=false",
                "netwatch.metrics.scheduler.enabled=false",
                "netwatch.discovery.scheduler.enabled=false",
                "netwatch.system-metrics.scheduler.enabled=false",
                "netwatch.trigger.scheduler.enabled=false",
                "netwatch.notification.scheduler.enabled=false"
        }
)
@Testcontainers
@Transactional
class TopologyRepositoryIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_topology_test")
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
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TopologyRepository repository;

    @Autowired
    private LldpLinkPersistenceService lldpPersistence;

    @Autowired
    private RcaService rcaService;

    private Long routerId;

    private Long switchId;

    private Long serverId;

    private Long routerInterfaceId;

    private Long switchInterfaceId;

    @BeforeEach
    void setUp() {

        routerId = createDevice(
                "Core Router",
                "192.168.56.1",
                "ROUTER"
        );

        switchId = createDevice(
                "Access Switch",
                "192.168.56.2",
                "SWITCH"
        );

        serverId = createDevice(
                "Application Server",
                "192.168.56.3",
                "SERVER"
        );

        routerInterfaceId = createInterface(
                routerId,
                1,
                "ge-0/0/0",
                "UP",
                "UP"
        );

        switchInterfaceId = createInterface(
                switchId,
                1,
                "Gi1/0/1",
                "UP",
                "UP"
        );
    }

    @Test
    void shouldFindTopologyNodes() {

        List<TopologyNode> nodes =
                repository.findNodes();

        TopologyNode router = nodes.stream()

                .filter(node ->
                        node.id().equals(routerId)
                )

                .findFirst()

                .orElseThrow();

        assertEquals(
                "Core Router",
                router.name()
        );

        assertEquals(
                DeviceType.ROUTER,
                router.deviceType()
        );

        assertTrue(router.enabled());
    }

    @Test
    void shouldIncludeDisabledDevices() {

        jdbcTemplate.update(
                """
                UPDATE devices
                SET enabled = FALSE
                WHERE id = ?
                """,
                serverId
        );

        TopologyNode server =
                repository.findNodes()

                        .stream()

                        .filter(node ->
                                node.id().equals(serverId)
                        )

                        .findFirst()

                        .orElseThrow();

        assertFalse(server.enabled());
    }

    @Test
    void shouldFindLinkWithInterfaceInformation() {

        Long linkId = createLink(

                routerId,
                switchId,

                routerInterfaceId,
                switchInterfaceId,

                "Core Uplink",
                "FIBER"
        );

        TopologyLink link = repository
                .findLinkById(linkId)
                .orElseThrow();

        assertEquals(
                routerId,
                link.sourceDeviceId()
        );

        assertEquals(
                switchId,
                link.targetDeviceId()
        );

        assertEquals(
                routerInterfaceId,
                link.sourceInterfaceId()
        );

        assertEquals(
                switchInterfaceId,
                link.targetInterfaceId()
        );

        assertEquals(
                "ge-0/0/0",
                link.sourceInterfaceName()
        );

        assertEquals(
                "Gi1/0/1",
                link.targetInterfaceName()
        );

        assertEquals(
                "UP",
                link.sourceOperStatus()
        );

        assertEquals(
                "UP",
                link.targetOperStatus()
        );

        assertEquals(
                "FIBER",
                link.linkType()
        );

        assertNotNull(
                link.sourceLastPolledAt()
        );

        assertNotNull(
                link.targetLastPolledAt()
        );

        assertNotNull(link.createdAt());
    }

    @Test
    void shouldFindLinksInBothDirections() {

        Long linkId = createLink(

                routerId,
                switchId,

                routerInterfaceId,
                switchInterfaceId,

                "Core Uplink",
                "ETHERNET"
        );

        List<TopologyLink> routerLinks =
                repository.findLinksByDeviceId(
                        routerId
                );

        List<TopologyLink> switchLinks =
                repository.findLinksByDeviceId(
                        switchId
                );

        assertEquals(1, routerLinks.size());

        assertEquals(1, switchLinks.size());

        assertEquals(
                linkId,
                routerLinks.getFirst().id()
        );

        assertEquals(
                linkId,
                switchLinks.getFirst().id()
        );
    }

    @Test
    void shouldReturnEmptyLinksForIsolatedDevice() {

        createLink(

                routerId,
                switchId,

                routerInterfaceId,
                switchInterfaceId,

                "Core Uplink",
                "ETHERNET"
        );

        assertTrue(
                repository.findLinksByDeviceId(
                        serverId
                ).isEmpty()
        );
    }

    @Test
    void shouldFindAllTopologyLinks() {

        Long linkId = createLink(

                routerId,
                switchId,

                routerInterfaceId,
                switchInterfaceId,

                "Core Uplink",
                "ETHERNET"
        );

        assertTrue(
                repository.findLinks()

                        .stream()

                        .anyMatch(link ->
                                link.id().equals(linkId)
                        )
        );
    }

    @Test
    void shouldReturnEmptyForMissingLink() {

        assertTrue(
                repository.findLinkById(
                        Long.MAX_VALUE
                ).isEmpty()
        );
    }

    @Test
    void shouldReadUpdatedInterfaceStatus() {

        Long linkId = createLink(

                routerId,
                switchId,

                routerInterfaceId,
                switchInterfaceId,

                "Core Uplink",
                "ETHERNET"
        );

        jdbcTemplate.update(
                """
                UPDATE network_interfaces
                SET oper_status = 'DOWN',
                    last_polled_at = clock_timestamp()
                WHERE id = ?
                """,
                switchInterfaceId
        );

        TopologyLink link = repository
                .findLinkById(linkId)
                .orElseThrow();

        assertEquals(
                "UP",
                link.sourceOperStatus()
        );

        assertEquals(
                "DOWN",
                link.targetOperStatus()
        );
    }

    private Long createDevice(
            String name,
            String host,
            String type) {

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO devices (
                    name,
                    host,
                    device_type,
                    enabled
                )
                VALUES (?, ?, ?, TRUE)
                RETURNING id
                """,

                Long.class,

                name,
                host,
                type
        );
    }

    private Long createInterface(
            Long deviceId,
            int index,
            String name,
            String adminStatus,
            String operStatus) {

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO network_interfaces (
                    device_id,
                    interface_index,
                    name,
                    speed_bps,
                    admin_status,
                    oper_status,
                    last_polled_at
                )
                VALUES (
                    ?, ?, ?, 1000000000,
                    ?, ?, clock_timestamp()
                )
                RETURNING id
                """,

                Long.class,

                deviceId,

                index,

                name,

                adminStatus,

                operStatus
        );
    }

    private Long createLink(
            Long sourceDeviceId,
            Long targetDeviceId,
            Long sourceInterfaceId,
            Long targetInterfaceId,
            String name,
            String linkType) {

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO network_links (
                    source_device_id,
                    target_device_id,
                    source_interface_id,
                    target_interface_id,
                    name,
                    link_type
                )
                VALUES (?, ?, ?, ?, ?, ?)
                RETURNING id
                """,

                Long.class,

                sourceDeviceId,

                targetDeviceId,

                sourceInterfaceId,

                targetInterfaceId,

                name,

                linkType
        );
    }

    @Test
    void shouldFindInterfaceIdentities() {

        jdbcTemplate.update(
                """
                UPDATE network_interfaces
                SET mac_address = ?
                WHERE id = ?
                """,
                "00:11:22:33:44:55",
                routerInterfaceId
        );

        var identity = repository.findInterfaceIdentities()
                .stream()
                .filter(item ->
                        routerInterfaceId.equals(item.id()))
                .findFirst()
                .orElseThrow();

        assertEquals(
                routerId,
                identity.deviceId()
        );

        assertEquals(
                "ge-0/0/0",
                identity.name()
        );

        assertEquals(
                "00:11:22:33:44:55",
                identity.macAddress()
        );
    }


    @Test
    void shouldPersistConfirmedLldpLink() {

        Long id = lldpPersistence.persist(
                confirmedLldpLink(),
                "FIBER"
        ).orElseThrow();

        var link = repository.findLinkById(id)
                .orElseThrow();

        assertEquals("FIBER", link.linkType());

        assertTrue(link.name().startsWith("LLDP"));

        assertEquals(
                Math.min(routerId, switchId),
                link.sourceDeviceId()
        );

        assertEquals(
                Math.max(routerId, switchId),
                link.targetDeviceId()
        );
    }

    @Test
    void shouldPreventDuplicateAndReverseLldpLinks() {

        ConfirmedLink link = confirmedLldpLink();

        assertTrue(
                lldpPersistence.persist(
                        link, "FIBER"
                ).isPresent()
        );

        assertTrue(
                lldpPersistence.persist(
                        link, "FIBER"
                ).isEmpty()
        );

        ConfirmedLink reverse = new ConfirmedLink(
                switchId,
                routerId,
                switchInterfaceId,
                routerInterfaceId
        );

        assertTrue(
                lldpPersistence.persist(
                        reverse, "FIBER"
                ).isEmpty()
        );
    }

    @Test
    void shouldPreserveExistingManualLink() {

        Long existingId = jdbcTemplate.queryForObject(
                """
                INSERT INTO network_links (
                    source_device_id,
                    target_device_id,
                    source_interface_id,
                    target_interface_id,
                    name,
                    link_type
                )
                VALUES (?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                routerId,
                switchId,
                routerInterfaceId,
                switchInterfaceId,
                "Manual Uplink",
                "FIBER"
        );

        assertTrue(
                lldpPersistence.persist(
                        confirmedLldpLink(),
                        "FIBER"
                ).isEmpty()
        );

        var existing = repository.findLinkById(existingId)
                .orElseThrow();

        assertEquals(
                "Manual Uplink",
                existing.name()
        );
    }

    @Test
    void shouldRejectLldpLinkForDisabledDevice() {

        jdbcTemplate.update(
                """
                UPDATE devices
                SET enabled = FALSE
                WHERE id = ?
                """,
                switchId
        );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> lldpPersistence.persist(
                        confirmedLldpLink(),
                        "FIBER"
                )
        );

        assertEquals(
                409,
                exception.getStatusCode().value()
        );
    }

    @Test
    void shouldRejectIncorrectLldpInterfaceOwnership() {

        ConfirmedLink invalid = new ConfirmedLink(
                routerId,
                switchId,
                switchInterfaceId,
                routerInterfaceId
        );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> lldpPersistence.persist(
                        invalid,
                        "FIBER"
                )
        );

        assertEquals(
                400,
                exception.getStatusCode().value()
        );
    }

    private ConfirmedLink confirmedLldpLink() {

        return new ConfirmedLink(
                routerId,
                switchId,
                routerInterfaceId,
                switchInterfaceId
        );
    }


    @Test
    void shouldCorrelateRealDatabaseIncidents() {

        lldpPersistence.persist(
                confirmedLldpLink(), "FIBER"
        ).orElseThrow();

        Instant start = Instant.now().minusSeconds(30);

        Long first = createRcaIncident(
                routerId, "ICMP", start
        );

        Long second = createRcaIncident(
                switchId, "ICMP", start.plusSeconds(5)
        );

        var result = rcaService.analyze(60);

        var group = result.groups().stream()
                .filter(item -> item.incidents().stream()
                        .anyMatch(failure ->
                                first.equals(failure.incidentId())))
                .findFirst()
                .orElseThrow();

        assertTrue(group.correlated());

        assertEquals(
                first,
                group.rootCandidate().incidentId()
        );

        assertTrue(
                group.incidents().stream()
                        .anyMatch(failure ->
                                second.equals(failure.incidentId()))
        );
    }

    @Test
    void shouldSeparateUnconnectedDatabaseIncidents() {

        Instant start = Instant.now().minusSeconds(30);

        Long first = createRcaIncident(
                routerId, "ICMP", start
        );

        Long second = createRcaIncident(
                switchId, "ICMP", start.plusSeconds(5)
        );

        var result = rcaService.analyze(60);

        var group = result.groups().stream()
                .filter(item -> item.incidents().stream()
                        .anyMatch(failure ->
                                first.equals(failure.incidentId())))
                .findFirst()
                .orElseThrow();

        assertFalse(group.correlated());

        assertNull(group.rootCandidate());

        assertFalse(
                group.incidents().stream()
                        .anyMatch(failure ->
                                second.equals(failure.incidentId()))
        );
    }

    @Test
    void shouldIncludeTcpIncidentsInRca() {

        Long incidentId = createRcaIncident(
                routerId,
                "TCP",
                Instant.now().minusSeconds(10)
        );

        assertTrue(
                repository.findRcaFailures().stream()
                        .anyMatch(failure ->
                                incidentId.equals(failure.incidentId())
                                        && "TCP".equals(failure.kind()))
        );
    }

    @Test
    void shouldExcludeDisabledDevicesFromRca() {

        Long incidentId = createRcaIncident(
                routerId,
                "ICMP",
                Instant.now().minusSeconds(10)
        );

        jdbcTemplate.update(
                """
                UPDATE devices
                SET enabled = FALSE
                WHERE id = ?
                """,
                routerId
        );

        assertFalse(
                repository.findRcaFailures().stream()
                        .anyMatch(failure ->
                                incidentId.equals(failure.incidentId()))
        );
    }

    private Long createRcaIncident(
            Long deviceId,
            String checkType,
            Instant openedAt) {

        Long checkId = jdbcTemplate.queryForObject(
                """
                INSERT INTO monitoring_checks (
                    device_id,
                    name,
                    check_type,
                    port,
                    interval_seconds,
                    timeout_ms,
                    failure_threshold,
                    enabled,
                    status
                )
                VALUES (?, ?, ?, ?, 10, 1000, 3, TRUE, 'DOWN')
                RETURNING id
                """,
                Long.class,
                deviceId,
                "RCA Test " + java.util.UUID.randomUUID(),
                checkType,
                "TCP".equals(checkType) ? 443 : null
        );

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO incidents (
                    check_id,
                    title,
                    description,
                    severity,
                    status,
                    opened_at
                )
                VALUES (?, ?, ?, 'MAJOR', 'OPEN', ?)
                RETURNING id
                """,
                Long.class,
                checkId,
                "RCA laboratory incident",
                "Device monitoring failure",
                OffsetDateTime.ofInstant(
                        openedAt,
                        ZoneOffset.UTC
                )
        );
    }


}
