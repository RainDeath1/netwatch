package com.netwatch.report;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.netwatch.sla.engine.*;
import com.netwatch.sla.service.SlaService;
import com.netwatch.sla.repository.SlaRepository;
import com.netwatch.web.controller.ReportsPageController;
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
class ReportLabIntegrationTest {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    private JdbcTemplate db;
    private ReportService service;
    private static final OffsetDateTime START = OffsetDateTime.parse("2020-01-01T12:00:00Z");

    @BeforeEach
    void setup() throws IOException {
        var source = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        db = new JdbcTemplate(source);
        // A fresh, private schema per test, only in this disposable container.
        String schema = "report_" + java.util.UUID.randomUUID().toString().replace("-", "");
        db.execute("CREATE SCHEMA " + schema);
        source.setSchema(schema);
        for (String migration : new String[]{"V1__create_devices", "V2__create_monitoring_checks",
                "V3__create_check_results", "V15__extend_check_result_status", "V4__create_incidents", "V5__create_network_interfaces", "V6__create_metrics","V7__create_network_links",
                "V14__unique_monitoring_checks", "V16__add_monitoring_scheduler_fields",
                "V17__add_incident_severity", "V20__create_metric_triggers",
                "V21__extend_incidents_for_metric_triggers"}) {
            try (var input = Objects.requireNonNull(getClass().getResourceAsStream(
                    "/db/migration/" + migration + ".sql"))) {
                db.execute(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        db.execute("""
                INSERT INTO devices(name,host,device_type) VALUES ('Lab','127.0.0.1','SERVER'),('Other','localhost','SERVER');
                INSERT INTO monitoring_checks(device_id,name,check_type,interval_seconds,status) VALUES (1,'Local','ICMP',10,'UP');
                INSERT INTO network_interfaces(device_id,interface_index,name) VALUES(1,1,'testport0');
                INSERT INTO metric_triggers(device_id,interface_id,name,metric_name,comparison_operator,threshold_value,recovery_value)
                VALUES(1,1,'Link','interface.link.down','GT',0.5,0);
                """);
        for (String table : List.of("devices","monitoring_checks","network_interfaces","metric_triggers")) {
            db.update("UPDATE "+table+" SET created_at=?", START.minusDays(1));
        }
        db.update("INSERT INTO incidents(trigger_id,title,opened_at,resolved_at,status,severity) VALUES(1,'Link',?,?,'RESOLVED','CRITICAL')",
                START.minusSeconds(5),START.plusSeconds(15));
        db.update("INSERT INTO incidents(check_id,title,opened_at) VALUES(1,'Check',?)",START.plusSeconds(40));
        service = new ReportService(new NamedParameterJdbcTemplate(db),
                new SlaService(new SlaRepository(db), new SlaCalculator(),
                        new SlaCoverageCalculator(), new SlaStatisticsCalculator()));
    }

    private ReportService.Report report(String type, Long id) {
        return new ReportController(service).generate(type,id,START.toInstant(),START.plusMinutes(1).toInstant(),new BigDecimal("99.9"));
    }

    @Test
    void countsBothSourcesWithoutDuplicates() {
        var rows = report("summary",null).rows();
        assertEquals(2,rows.size());
        assertEquals(List.of(2L,1L,1L,1L,1L), rows.getFirst().subList(4,9));
        assertEquals(0L,rows.getLast().get(4));
    }

    @Test
    void clipsOpenAndPreviousIncidents() {
        var rows = report("incidents",1L).rows();
        assertEquals(2,rows.size());
        assertEquals(20,((Number)rows.getFirst().getLast()).intValue());
        assertEquals(15,((Number)rows.getLast().getLast()).intValue());
        assertNull(rows.getFirst().get(7));
        assertTrue(report("incidents",2L).rows().isEmpty());
    }

    @Test
    void countsRecoveriesIndependently() {
        var row=report("triggers",null).rows().getFirst();
        assertEquals(0L,row.get(7));
        assertEquals(1L,row.get(8));
        assertNull(row.get(9));
        assertNotNull(row.get(10));
    }

    @Test
    void distinguishesLastCounterFromAverageRate() {
        for (int value : List.of(2,8)) {
            for (String metric : List.of("interface.in.bps","interface.in.errors","interface.out.utilization")) {
                db.update("INSERT INTO metrics(device_id,interface_id,metric_name,metric_value,collected_at) VALUES(1,1,?,?,?)",
                        metric,value,START.plusSeconds(value));
            }
        }
        var row=report("interfaces",1L).rows().getFirst();
        assertEquals(5,((Number)row.get(2)).intValue());
        assertNull(row.get(3));
        assertEquals(8,((Number)row.get(5)).intValue());
        assertEquals(8,((Number)row.get(6)).intValue());
    }

    @Test
    void includesStartAndExcludesEnd() {
        for(int i : List.of(0,60)) db.update("INSERT INTO check_results(check_id,status,checked_at) VALUES(1,'UP',?)",START.plusSeconds(i));
        var row=report("devices",1L).rows().getFirst();
        assertEquals("UP",row.get(6));
        assertEquals(1L,row.get(7));
    }

    @Test
    void usesCheckSlaWithoutTriggerDowntime() {
        var row=report("sla",null).rows().getFirst();
        assertEquals(1,row.get(7));
        assertNull(row.get(4));
        assertEquals("Недостаточно данных",row.getLast());
    }

    @Test
    void rejectsInvalidParameters() {
        assertThrows(ResponseStatusException.class,()->report("other",null));
        assertThrows(ResponseStatusException.class,()->report("summary",99L));
        Instant start=START.toInstant();
        assertThrows(ResponseStatusException.class,()->service.generate("sla",null,start,start.plusSeconds(5),BigDecimal.ZERO));
        assertThrows(ResponseStatusException.class,()->service.generate("summary",null,start,start.plusSeconds(32*86400),BigDecimal.ONE));
    }

    @Test
    void exposesReadOnlyPageForViewer() {
        var auth = new UsernamePasswordAuthenticationToken("reader",null,List.of(new SimpleGrantedAuthority("ROLE_VIEWER")));
        var model = new ExtendedModelMap();
        new com.netwatch.web.controller.PageModelAdvice().populate(auth, model);
        assertEquals("reports",new ReportsPageController().reports(model));
        assertEquals("reports",model.get("activePage"));
        assertEquals(false,model.get("isAdmin"));
    }
}
