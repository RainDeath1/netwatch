package com.netwatch.notification;

import com.netwatch.common.ExecutionLimits;
import com.netwatch.notification.enums.NotificationStatus;
import com.netwatch.notification.repository.NotificationRepository;
import com.netwatch.notification.service.NotificationHistoryService;
import com.netwatch.web.controller.NotificationsPageController;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class NotificationsPageIntegrationTest {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    @Test void filtersBeforePaginationAndExcludesUpperBound() throws Exception {
        var source = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        var db = new JdbcTemplate(source);
        String schema = "notify_" + UUID.randomUUID().toString().replace("-", "");
        db.execute("CREATE SCHEMA " + schema);
        source.setSchema(schema);
        db.execute("CREATE TABLE incidents(id bigint PRIMARY KEY); INSERT INTO incidents VALUES(1),(2),(3),(4)");
        for (String file : List.of("V11__create_notification_settings", "V12__create_notification_history",
                "V22__extend_notification_outbox")) {
            try (var in = getClass().getResourceAsStream("/db/migration/" + file + ".sql")) {
                db.execute(new String(Objects.requireNonNull(in).readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        db.execute("""
            INSERT INTO notification_history(incident_id, channel, recipient, event_type, message, status, created_at)
            SELECT id, 'EMAIL', 'test@example.org', 'PROBLEM', 'test',
                CASE WHEN id=3 THEN 'SENT' ELSE 'FAILED' END,
                timestamptz '2026-01-01 00:00:00+00' + id * interval '1 hour' FROM incidents
            """);
        var service = new NotificationHistoryService(new NotificationRepository(db, new ExecutionLimits(16, 120, 120, 3)));
        var start = Instant.parse("2026-01-01T01:00:00Z");
        var end = Instant.parse("2026-01-01T04:00:00Z");
        assertEquals(4, service.findAll(null,null,null,null,null,20,0).size());
        var page = service.findAll(null,null,null,NotificationStatus.FAILED,null,1,0,start,end);
        assertEquals(2L, page.getFirst().incidentId().longValue());
        var next = service.findAll(null,null,null,NotificationStatus.FAILED,null,1,1,start,end);
        assertEquals(1L, next.getFirst().incidentId().longValue());
        assertEquals(400, assertThrows(ResponseStatusException.class, () ->
                service.findAll(null,null,null,null,null,20,0,end,start)).getStatusCode().value());
    }

    @Test void adminCanManageAndOperatorCanRead() {
        var controller = new NotificationsPageController();
        for (String role : List.of("ADMIN","OPERATOR","VIEWER")) {
            var auth = new UsernamePasswordAuthenticationToken("test",null,
                    List.of(new SimpleGrantedAuthority("ROLE_" + role)));
            var model = new ExtendedModelMap();
            if (role.equals("VIEWER")) {
                assertEquals(403,assertThrows(ResponseStatusException.class, () ->
                        controller.notifications(auth,model,false)).getStatusCode().value());
            } else {
                new com.netwatch.web.controller.PageModelAdvice().populate(auth, model);
                assertEquals("notifications",controller.notifications(auth,model,false));
                assertEquals(role.equals("ADMIN"),model.get("isAdmin"));
                assertEquals(false,model.get("dispatcher"));
            }
        }
    }
}
