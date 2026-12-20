package com.netwatch.topology.integration;

import com.netwatch.topology.engine.RcaEngine;
import com.netwatch.topology.repository.TopologyRepository;
import com.netwatch.topology.service.RcaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class RcaLabIntegrationTest {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    private JdbcTemplate db;
    private RcaService service;
    private static final OffsetDateTime START = OffsetDateTime.parse("2026-12-19T12:00:00Z");

    @BeforeEach
    void setup() throws IOException {
        var source = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        db = new JdbcTemplate(source);
        // A fresh, private schema per test, only in this disposable container.
        String schema = "rca_" + java.util.UUID.randomUUID().toString().replace("-", "");
        db.execute("CREATE SCHEMA " + schema);
        source.setSchema(schema);
        for (String migration : new String[]{"V1__create_devices", "V2__create_monitoring_checks",
                "V4__create_incidents", "V5__create_network_interfaces", "V7__create_network_links",
                "V14__unique_monitoring_checks", "V16__add_monitoring_scheduler_fields",
                "V17__add_incident_severity", "V20__create_metric_triggers",
                "V21__extend_incidents_for_metric_triggers"}) {
            try (var input = Objects.requireNonNull(getClass().getResourceAsStream(
                    "/db/migration/" + migration + ".sql"))) {
                db.execute(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        service = new RcaService(new TopologyRepository(db), new RcaEngine());
    }

    private long device(int number) {
        return db.queryForObject("""
                INSERT INTO devices(name, host, device_type)
                VALUES (?, ?, 'SERVER') RETURNING id
                """, Long.class, "Node " + number, "192.0.2." + number);
    }

    private void link(long a, long b) {
        db.update("INSERT INTO network_links(source_device_id,target_device_id) VALUES (?,?)", a, b);
    }

    private void fail(long device, int seconds) {
        db.update("""
                WITH c AS (INSERT INTO monitoring_checks(device_id,name,check_type,status)
                           VALUES (?, 'Ping', 'ICMP', 'DOWN') RETURNING id)
                INSERT INTO incidents(check_id,title,opened_at) SELECT id,'Lab failure',? FROM c
                """, device, START.plusSeconds(seconds));
    }

    @Test
    void includesSnmpButNotCpuTrigger() {
        assertEquals(0, service.analyze(60).incidentCount());
        long a = device(1);
        fail(a, 0);
        db.update("UPDATE monitoring_checks SET check_type='SNMP',port=161");
        db.update("""
                WITH t AS (INSERT INTO metric_triggers(device_id,name,metric_name,
                  comparison_operator,threshold_value,recovery_value)
                  VALUES (?, 'Lab', 'system.cpu.utilization', 'GT', 90, 70) RETURNING id)
                INSERT INTO incidents(trigger_id,title) SELECT id,'Trigger incident' FROM t
                """, a);
        var result = service.analyze(60);
        assertEquals(1, result.incidentCount());
        assertEquals("SNMP", result.groups().getFirst().incidents().getFirst().kind());
    }

    @Test
    void groupsSevenAndPicksEarliestDevice() {
        long first = device(1);
        fail(first, 0);
        for (int n = 2; n <= 7; n++) {
            long member = device(n);
            link(member, first);
            fail(member, (n - 1) * 10);
        }
        var result = service.analyze(60);
        assertEquals(7, result.incidentCount());
        assertEquals(1, result.groupCount());
        assertEquals(1, result.correlatedGroupCount());
        assertEquals(first, result.groups().getFirst().rootCandidate().deviceId().longValue());
        assertEquals(2, service.analyze(59).groupCount());
    }

    @Test
    void equalTimesLeaveCandidateEmpty() {
        long a = device(1), b = device(2);
        link(a, b);
        fail(a, 0);
        fail(b, 0);
        var result = service.analyze(60);
        assertEquals(1, result.correlatedGroupCount());
        assertNull(result.groups().getFirst().rootCandidate());
    }

    @Test
    void healthyIntermediateDoesNotJoinFailures() {
        long a = device(1), b = device(2), c = device(3);
        link(a, b);
        link(b, c);
        fail(a, 0);
        fail(c, 20);
        assertEquals(2, service.analyze(60).groupCount());
        assertEquals(0, service.analyze(60).correlatedGroupCount());
        fail(b, 10);
        assertEquals(1, service.analyze(60).groupCount());
    }

    @Test
    void excludesDisabledRecoveredAndClosed() {
        for (int n = 1; n <= 4; n++) fail(device(n), n);
        db.update("UPDATE devices SET enabled=false WHERE id=1");
        db.update("UPDATE monitoring_checks SET enabled=false WHERE device_id=2");
        db.update("UPDATE monitoring_checks SET status='UP' WHERE device_id=3");
        db.update("UPDATE incidents SET status='RESOLVED',resolved_at=opened_at WHERE id=4");
        assertEquals(0, service.analyze(60).incidentCount());
    }

    private void symptom(long device, String kind, int offset) {
        fail(device, offset);
        db.update("UPDATE monitoring_checks SET check_type=? WHERE device_id=? AND check_type='ICMP'",
                kind, device);
    }

    @Test
    void serviceSymptomsStayLocalAndNeverBecomeRoot() {
        long a = device(1), b = device(2);
        link(a, b);
        symptom(a, "HTTP", 1);
        symptom(a, "TCP", 2);
        symptom(a, "SNMP", 3);
        fail(b, 4);
        var local = service.analyze(60);
        assertEquals(4, local.incidentCount());
        assertEquals(2, local.groupCount());
        assertEquals(0, local.correlatedGroupCount());
        fail(a, 5);
        var joined = service.analyze(60);
        assertEquals(1, joined.correlatedGroupCount());
        assertNull(joined.groups().getFirst().rootCandidate());
    }

    private long downPort(long device, int index, int offset) {
        long port = db.queryForObject("""
                INSERT INTO network_interfaces(device_id,interface_index,name,admin_status,
                    oper_status,last_polled_at) VALUES (?, ?, ?, 'UP','LOWER_LAYER_DOWN',now())
                RETURNING id
                """, Long.class, device, index, "port" + index);
        db.update("""
                WITH t AS (INSERT INTO metric_triggers(device_id,interface_id,name,metric_name,
                   comparison_operator,threshold_value,recovery_value,state,last_value)
                   VALUES (?, ?, 'Cable','interface.link.down','GT',0.5,0,'PROBLEM',1) RETURNING id)
                INSERT INTO incidents(trigger_id,title,opened_at) SELECT id,'Link down',? FROM t
                """, device, port, START.plusSeconds(offset));
        return port;
    }

    @Test
    void linkEvidenceMustMatchBothEndpoints() {
        long a = device(1), b = device(2);
        long p = downPort(a, 2, 0), q = downPort(b, 3, 5);
        downPort(a, 4, 3);
        downPort(b, 5, 4);
        db.update("""
                INSERT INTO network_links(source_device_id,target_device_id,source_interface_id,
                  target_interface_id) VALUES (?,?,?,?)
                """, b, a, q, p);
        var r = service.analyze(60);
        assertEquals(3, r.groupCount());
        assertEquals(1, r.correlatedGroupCount());
        var group = r.groups().getFirst();
        assertEquals(2, group.incidents().size());
        assertEquals("port2", group.rootCandidate().interfaceName());
        assertEquals(q, group.incidents().getLast().interfaceId().longValue());
    }

    @Test
    void linkCorrelatesWithPeerIcmpOnlyWhileFreshAndDown() {
        long a = device(1), b = device(2);
        long p = downPort(a, 1, 0);
        fail(b, 10);
        link(a, b);
        assertEquals(0, service.analyze(60).correlatedGroupCount());
        db.update("UPDATE network_links SET source_interface_id=?", p);
        assertEquals(1, service.analyze(60).correlatedGroupCount());
        db.update("UPDATE network_interfaces SET admin_status='DOWN'");
        assertEquals(1, service.analyze(60).incidentCount());
        db.update("UPDATE network_interfaces SET admin_status='UP',last_polled_at=now()-interval '1 hour'");
        assertEquals(1, service.analyze(60).incidentCount());
        db.update("UPDATE network_interfaces SET oper_status='UP',last_polled_at=now()");
        assertEquals(1, service.analyze(60).incidentCount());
    }

    @Test
    void rejectsInvalidWindow() {
        assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> service.analyze(0));
        assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> service.analyze(3601));
    }
}
