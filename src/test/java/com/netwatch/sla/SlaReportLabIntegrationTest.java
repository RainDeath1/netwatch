package com.netwatch.sla;

import com.netwatch.sla.engine.*;
import com.netwatch.sla.service.SlaService;
import com.netwatch.sla.repository.SlaRepository;
import com.netwatch.sla.model.SlaTargetResult.Status;
import com.netwatch.sla.dto.SlaReportResponse;
import com.netwatch.web.controller.SlaPageController;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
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
class SlaReportLabIntegrationTest {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    private JdbcTemplate db;
    private SlaService service;
    private static final OffsetDateTime START = OffsetDateTime.parse("2020-01-01T12:00:00Z");

    @BeforeEach
    void setup() throws IOException {
        var source = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        db = new JdbcTemplate(source);
        // A fresh, private schema per test, only in this disposable container.
        String schema = "sla_" + java.util.UUID.randomUUID().toString().replace("-", "");
        db.execute("CREATE SCHEMA " + schema);
        source.setSchema(schema);
        for (String migration : new String[]{"V1__create_devices", "V2__create_monitoring_checks",
                "V3__create_check_results", "V15__extend_check_result_status", "V4__create_incidents", "V5__create_network_interfaces", "V7__create_network_links",
                "V14__unique_monitoring_checks", "V16__add_monitoring_scheduler_fields",
                "V17__add_incident_severity", "V20__create_metric_triggers",
                "V21__extend_incidents_for_metric_triggers"}) {
            try (var input = Objects.requireNonNull(getClass().getResourceAsStream(
                    "/db/migration/" + migration + ".sql"))) {
                db.execute(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        db.execute("INSERT INTO devices(name,host,device_type) VALUES ('Lab','127.0.0.1','SERVER')");
        db.execute("INSERT INTO monitoring_checks(device_id,name,check_type,interval_seconds) VALUES(1,'Lab','SNMP',10)");
        service = new SlaService(new SlaRepository(db), new SlaCalculator(),
                new SlaCoverageCalculator(), new SlaStatisticsCalculator());
    }

    private void sample(int second, String status) {
        db.update("INSERT INTO check_results(check_id,status,checked_at) VALUES (1,?,?)",
                status, START.plusSeconds(second));
    }

    private SlaReportResponse report() {
        return service.calculate(1L, START.toInstant(), START.plusSeconds(60).toInstant(), new BigDecimal("99.9"));
    }

    @Test
    void missingHistoryHasNoAvailability() {
        var result = report();
        assertNull(result.coverage().availabilityPercent());
        assertEquals(Status.INSUFFICIENT_DATA, result.target().status());
        assertNull(result.reliability().mttrSeconds());
    }

    @Test
    void separatesUnknownAndExpiredObservations() {
        sample(-5,"UP");
        sample(15,"UNKNOWN");
        sample(60,"DOWN");
        var result = report();
        assertEquals(15, result.coverage().uptimeSeconds().intValueExact());
        assertEquals(20, result.coverage().unknownSeconds().intValueExact());
        assertEquals(25, result.coverage().noDataSeconds().intValueExact());
        assertEquals(100, result.coverage().availabilityPercent().intValueExact());
        assertEquals(Status.INSUFFICIENT_DATA, result.target().status());
    }

    @Test
    void downtimeBreachesTargetEvenWithoutRecordedIncident() {
        sample(0,"DOWN");
        var result = report();
        assertEquals(Status.BREACHED, result.target().status());
        assertTrue(result.target().remainingDowntimeSeconds().signum() < 0);
        assertEquals(0, result.incidents().outageCount());
    }

    @Test
    void triggerDoesNotReduceCheckAvailability() {
        db.execute("INSERT INTO network_interfaces(device_id,interface_index,name) VALUES(1,1,'testport0')");
        db.execute("""
                INSERT INTO metric_triggers(device_id,interface_id,name,metric_name,comparison_operator,
                threshold_value,recovery_value) VALUES(1,1,'Link','interface.link.down','GT',0.5,0)
                """);
        db.update("INSERT INTO incidents(trigger_id,title,opened_at) VALUES(1,'Link down',?)",START);
        for(int i=0;i<60;i+=10) sample(i,"UP");
        var result = report();
        assertEquals(0, result.incidents().outageCount());
        assertEquals(Status.MET, result.target().status());
    }

    @Test
    void calculatesCompletedRepairAndOperatingIntervals() {
        for(int i : new int[]{5,35}) {
            db.update("""
                    INSERT INTO incidents(check_id,title,status,opened_at,resolved_at)
                    VALUES(1,'SNMP','RESOLVED',?,?)
                    """,START.plusSeconds(i),START.plusSeconds(i+10));
        }
        var result = report();
        assertEquals(2, result.incidents().outageCount());
        assertEquals(20, result.incidents().recordedDowntimeSeconds().intValueExact());
        assertEquals(10, result.reliability().mttrSeconds().intValueExact());
        assertEquals(20, result.reliability().mtbfSeconds().intValueExact());
    }

    @Test
    void validatesLimits() {
        Instant start = START.toInstant();
        assertThrows(ResponseStatusException.class, () -> service.calculate(1L,start,start.plusSeconds(31L*86400+1),BigDecimal.ONE));
        assertThrows(ResponseStatusException.class, () -> service.calculate(1L,start,start.plusSeconds(60),BigDecimal.ZERO));
        assertThrows(ResponseStatusException.class, () -> service.calculate(1L,start,start.plusSeconds(60),new BigDecimal("100.1")));
    }

    @Test
    void forwardsMenuRoleAndActivePage() {
        var auth = new UsernamePasswordAuthenticationToken("reader",null,List.of(new SimpleGrantedAuthority("ROLE_VIEWER")));
        var model = new ExtendedModelMap();
        new com.netwatch.web.controller.PageModelAdvice().populate(auth, model);
        assertEquals("sla",new SlaPageController().sla(model));
        assertEquals("sla",model.get("activePage"));
        assertEquals(false,model.get("isAdmin"));
    }
}
