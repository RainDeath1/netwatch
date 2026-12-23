package com.netwatch.security.user;

import com.netwatch.security.session.VersionedJdbcUserDetailsService;
import com.netwatch.security.session.VersionedUser;
import com.netwatch.web.controller.UsersPageController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class UsersAdminIntegrationTest {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    private static final String ORIGINAL = "Lab-original-20";
    private static final String NEW = "Lab-updated-20";
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final VersionedJdbcUserDetailsService identities = new VersionedJdbcUserDetailsService();
    private UserManagementService users;
    private TransactionTemplate tx;
    private UserResponse admin;
    private UserResponse viewer;

    @BeforeEach
    void setup() throws IOException {
        var source = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        var db = new JdbcTemplate(source);
        String schema = "accounts_" + UUID.randomUUID().toString().replace("-", "");
        db.execute("CREATE SCHEMA " + schema);
        source.setSchema(schema);
        for (String migration : List.of("V8__create_users", "V9__create_roles",
                "V10__create_user_roles", "V24__user_security_version")) {
            try (var stream = getClass().getResourceAsStream("/db/migration/" + migration + ".sql")) {
                db.execute(new String(Objects.requireNonNull(stream).readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        identities.setDataSource(source);
        users = new UserManagementService(db, encoder);
        tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        admin = create("admin", "ROLE_ADMIN");
        viewer = create("reader", "ROLE_VIEWER");
    }

    private <T> T write(Supplier<T> action) {
        return tx.execute(status -> action.get());
    }

    private UserResponse create(String login, String role) {
        return write(() -> users.create(new CreateUserRequest(login, login + "@example.org", ORIGINAL, login, role)));
    }

    private VersionedUser read(String login) {
        return (VersionedUser) identities.loadUserByUsername(login);
    }

    private void reject(int code, Runnable action) {
        var ex = assertThrows(ResponseStatusException.class, action::run);
        assertEquals(code, ex.getStatusCode().value());
    }

    @Test void createAndEdit() {
        assertEquals(2, users.findAll().size());
        var edited = write(() -> users.update(viewer.id(), new UpdateUserRequest("new@example.org", "Иван Иванов")));
        assertEquals("Иван Иванов", edited.fullName());
        assertEquals(List.of("ROLE_VIEWER"), edited.roles());
        assertTrue(encoder.matches(ORIGINAL, read("reader").getPassword()));
    }

    @Test void rejectDuplicatesAndUnknownRoles() {
        reject(409, () -> create("reader", "ROLE_OPERATOR"));
        reject(409, () -> write(() -> users.update(viewer.id(), new UpdateUserRequest(admin.email(), "Имя"))));
        reject(400, () -> create("guest", "ROLE_OTHER"));
        assertEquals(2, users.findAll().size());
    }

    @Test void protectOnlyActiveAdmin() {
        var spare = create("spare", "ROLE_ADMIN");
        write(() -> users.updateEnabled(spare.id(), new UpdateUserEnabledRequest(false)));
        reject(409, () -> write(() -> users.updateEnabled(admin.id(), new UpdateUserEnabledRequest(false))));
        reject(409, () -> write(() -> users.updateRole(admin.id(), new UpdateUserRoleRequest("ROLE_OPERATOR"))));
        assertTrue(read("admin").isEnabled());
    }

    @Test void roleAndBlockInvalidateSessions() {
        long v = read("reader").getSecurityVersion();
        var changed = write(() -> users.updateRole(viewer.id(), new UpdateUserRoleRequest("ROLE_OPERATOR")));
        assertEquals(List.of("ROLE_OPERATOR"), changed.roles());
        assertEquals(v + 1, read("reader").getSecurityVersion());
        write(() -> users.updateEnabled(viewer.id(), new UpdateUserEnabledRequest(false)));
        assertFalse(read("reader").isEnabled());
        write(() -> users.updateEnabled(viewer.id(), new UpdateUserEnabledRequest(true)));
        assertTrue(read("reader").isEnabled());
        assertEquals(v + 3, read("reader").getSecurityVersion());
    }

    @Test void resetPassword() {
        long v = read("reader").getSecurityVersion();
        tx.executeWithoutResult(status -> users.updatePassword(viewer.id(), new UpdateUserPasswordRequest(NEW)));
        assertTrue(encoder.matches(NEW, read("reader").getPassword()));
        assertEquals(v + 1, read("reader").getSecurityVersion());
    }

    @Test void ownPasswordUsesPrincipal() {
        var principal = read("reader");
        var auth = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        var body = new AccountPasswordController.PasswordChange(ORIGINAL, NEW);
        assertFalse(body.toString().contains(NEW));
        assertEquals(204, write(() -> new AccountPasswordController(users).change(auth, body)).getStatusCode().value());
        assertTrue(encoder.matches(NEW, read("reader").getPassword()));
        assertTrue(encoder.matches(ORIGINAL, read("admin").getPassword()));
        assertEquals(principal.getSecurityVersion() + 1, read("reader").getSecurityVersion());
    }

    @Test void rejectWrongOldSameShortOrOversizePassword() {
        for (String next : List.of(ORIGINAL, "short", "я".repeat(37))) {
            reject(400, () -> tx.executeWithoutResult(s -> users.changeOwnPassword("reader", ORIGINAL, next)));
        }
        reject(400, () -> tx.executeWithoutResult(s -> users.changeOwnPassword("reader", "wrong", NEW)));
        assertTrue(encoder.matches(ORIGINAL, read("reader").getPassword()));
    }

    @Test void pageModelForEachRole() {
        create("operator", "ROLE_OPERATOR");
        for (String login : List.of("reader", "admin", "operator")) {
            var u = read(login);
            var auth = new UsernamePasswordAuthenticationToken(u, null, u.getAuthorities());
            var model = new ExtendedModelMap();
            new com.netwatch.web.controller.PageModelAdvice().populate(auth, model);
            assertEquals("account", new UsersPageController().account(model));
            assertEquals(login, model.get("username"));
            assertEquals(login.equals("admin"), model.get("isAdmin"));
        }
    }
}
