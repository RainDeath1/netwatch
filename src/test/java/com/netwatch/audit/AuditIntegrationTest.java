package com.netwatch.audit;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class AuditIntegrationTest {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");
    JdbcTemplate db;
    AuditController controller;
    AuditFilter filter;
    final UsernamePasswordAuthenticationToken admin = identity("ADMIN");

    static UsernamePasswordAuthenticationToken identity(String role) {
        return new UsernamePasswordAuthenticationToken(role.toLowerCase(Locale.ROOT),null,
                List.of(new SimpleGrantedAuthority("ROLE_"+role)));
    }

    @BeforeEach void setup() throws Exception {
        var source = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        db = new JdbcTemplate(source);
        String schema = "audit_"+UUID.randomUUID().toString().replace("-","");
        db.execute("CREATE SCHEMA "+schema);
        source.setSchema(schema);
        for (String name : List.of("V8__create_users","V13__create_audit_logs")) {
            try (var input = getClass().getResourceAsStream("/db/migration/"+name+".sql")) {
                db.execute(new String(Objects.requireNonNull(input).readAllBytes(),StandardCharsets.UTF_8));
            }
        }
        db.execute("INSERT INTO users(username,email,password_hash) VALUES ('admin','test@local','sensitive')");
        filter = new AuditFilter(db);
        controller = new AuditController(new AuditService(new AuditRepository(db)));
        SecurityContextHolder.getContext().setAuthentication(admin);
    }
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    void send(String method,String path,int status) throws Exception {
        var req = new MockHttpServletRequest(method,path);
        req.setRemoteAddr("127.0.0.1");
        req.setContent("sensitive".getBytes(StandardCharsets.UTF_8));
        req.addHeader("Authorization","sensitive");
        filter.doFilter(req,new MockHttpServletResponse(),(r,s) ->
            ((jakarta.servlet.http.HttpServletResponse)s).setStatus(status));
    }

    @Test void filtersAndPages() throws Exception {
        send("PUT","/api/users/7/roles",200);
        send("PUT","/api/users/7/enabled",403);
        send("DELETE","/api/devices/4",409);
        send("GET","/api/audit",200);
        var first = controller.list(admin,"DM","USER","",Instant.EPOCH,null,0,1);
        assertTrue(first.hasNext());
        assertEquals("DENIED",first.items().getFirst().result());
        assertEquals("USER_ROLE",controller.list(admin,"","USER","",null,null,1,1).items().getFirst().action());
        var failed = controller.list(admin,"","","FAILURE",null,null,0,25).items().getFirst();
        assertEquals(4L,failed.entityId().longValue());
        assertEquals("127.0.0.1",failed.ip());
        assertEquals(3,db.queryForObject("SELECT count(*) FROM audit_logs",Integer.class));
    }

    @Test void privateDataStaysOutOfAudit() throws Exception {
        send("PUT","/api/auth/password",204);
        send("PUT","/api/devices/4/snmp-profile",200);
        var rows = db.queryForList("SELECT row_to_json(a)::text FROM audit_logs a",String.class);
        assertEquals(2,rows.size());
        assertFalse(rows.toString().contains("sensitive"));
        assertEquals(1L,controller.list(admin,"","USER","",null,null,0,1).items().getFirst().entityId().longValue());
    }

    @Test void loginAndLogout() throws Exception {
        var req = new MockHttpServletRequest("POST","/login");
        req.setParameter("username","unknown");
        SecurityContextHolder.clearContext();
        filter.doFilter(req,new MockHttpServletResponse(),(r,s) ->
            ((jakarta.servlet.http.HttpServletResponse)s).sendRedirect("/login?error"));
        filter.doFilter(req,new MockHttpServletResponse(),(r,s) -> {
            SecurityContextHolder.getContext().setAuthentication(admin);
            ((jakarta.servlet.http.HttpServletResponse)s).sendRedirect("/dashboard");
        });
        filter.doFilter(new MockHttpServletRequest("POST","/logout"),new MockHttpServletResponse(),(r,s) -> {
            SecurityContextHolder.clearContext();
            ((jakarta.servlet.http.HttpServletResponse)s).sendRedirect("/login?logout");
        });
        var list = controller.list(admin,"","AUTH","",null,null,0,10).items();
        assertEquals(3,list.size());
        assertEquals("admin",list.get(0).username());
        assertEquals("SUCCESS",list.get(1).result());
        assertNull(list.get(2).username());
        assertEquals("FAILURE",list.get(2).result());
    }

    @Test void restrictions() {
        for (var auth : Arrays.asList(identity("VIEWER"),identity("OPERATOR"),null))
            assertEquals(403,assertThrows(ResponseStatusException.class,() ->
                controller.list(auth,"","","",null,null,0,25)).getStatusCode().value());
        assertEquals(400,assertThrows(ResponseStatusException.class,() ->
            controller.list(admin,"","","",null,null,0,101)).getStatusCode().value());
    }
}
