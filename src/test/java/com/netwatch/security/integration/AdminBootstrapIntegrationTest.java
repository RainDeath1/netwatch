
package com.netwatch.security.integration;

import com.netwatch.security.config.SecurityIdentityConfiguration;
import com.netwatch.security.service.AdminBootstrapService;
import com.netwatch.security.service.AdminBootstrapService.Result;

import org.flywaydb.core.Flyway;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.crypto.password.PasswordEncoder;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class AdminBootstrapIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_bootstrap_test")
                    .withUsername("test")
                    .withPassword("test");

    private static final String USERNAME = "admin";

    private static final String EMAIL =
            "admin@example.test";

    private static final String PASSWORD =
            "NetWatch-Test-2026!";

    private static JdbcTemplate jdbcTemplate;

    private static PasswordEncoder passwordEncoder;

    private static AdminBootstrapService service;

    @BeforeAll
    static void setUp() {

        var dataSource = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(),
                POSTGRES.getUsername(),
                POSTGRES.getPassword()
        );

        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .load()
                .migrate();

        jdbcTemplate = new JdbcTemplate(dataSource);

        passwordEncoder =
                new SecurityIdentityConfiguration()
                        .passwordEncoder();

        service = new AdminBootstrapService(
                jdbcTemplate,
                passwordEncoder,
                new DataSourceTransactionManager(
                        dataSource
                )
        );
    }

    @BeforeEach
    void cleanUsers() {

        jdbcTemplate.update("DELETE FROM users");
    }

    @Test
    void shouldCreateInitialAdministrator() {

        Result result = service.bootstrap(
                USERNAME,
                EMAIL,
                PASSWORD
        );

        assertEquals(Result.CREATED, result);

        assertEquals(1L, countUsers());

        assertEquals(1L, countAdministrators());

        assertTrue(Boolean.TRUE.equals(
                jdbcTemplate.queryForObject(
                        """
                        SELECT enabled
                        FROM users
                        WHERE username = ?
                        """,
                        Boolean.class,
                        USERNAME
                )
        ));
    }

    @Test
    void shouldStoreBcryptPasswordHash() {

        service.bootstrap(
                USERNAME,
                EMAIL,
                PASSWORD
        );

        String hash = findPasswordHash();

        assertNotEquals(PASSWORD, hash);

        assertTrue(
                passwordEncoder.matches(PASSWORD, hash)
        );
    }

    @Test
    void shouldNotOverwriteExistingAdministrator() {

        service.bootstrap(
                USERNAME,
                EMAIL,
                PASSWORD
        );

        String originalHash = findPasswordHash();

        Result result = service.bootstrap(
                USERNAME,
                EMAIL,
                "Different-Password-2026!"
        );

        assertEquals(Result.ALREADY_EXISTS, result);

        assertEquals(1L, countUsers());

        assertEquals(
                originalHash,
                findPasswordHash()
        );
    }

    @Test
    void shouldRejectExistingOperatorUsername() {

        createOperator(
                USERNAME,
                "operator@example.test"
        );

        assertThrows(
                IllegalStateException.class,
                () -> service.bootstrap(
                        USERNAME,
                        EMAIL,
                        PASSWORD
                )
        );

        assertEquals(1L, countUsers());

        assertEquals(0L, countAdministrators());
    }

    @Test
    void shouldRejectExistingEmail() {

        createOperator(
                "operator",
                EMAIL
        );

        assertThrows(
                IllegalStateException.class,
                () -> service.bootstrap(
                        USERNAME,
                        EMAIL,
                        PASSWORD
                )
        );

        assertEquals(1L, countUsers());

        assertEquals(0L, countAdministrators());
    }

    @Test
    void shouldRejectInvalidPasswords() {

        assertThrows(
                IllegalArgumentException.class,
                () -> service.bootstrap(
                        USERNAME,
                        EMAIL,
                        "123456"
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.bootstrap(
                        USERNAME,
                        EMAIL,
                        "a".repeat(73)
                )
        );

        assertEquals(0L, countUsers());
    }

    @Test
    void shouldNotCreateAnotherAdminWhenExistingIsDisabled() {

        service.bootstrap(
                USERNAME,
                EMAIL,
                PASSWORD
        );

        jdbcTemplate.update(
                """
                UPDATE users
                SET enabled = FALSE
                WHERE username = ?
                """,
                USERNAME
        );

        Result result = service.bootstrap(
                "another-admin",
                "another@example.test",
                PASSWORD
        );

        assertEquals(Result.ALREADY_EXISTS, result);

        assertEquals(1L, countUsers());

        assertEquals(1L, countAdministrators());

        assertFalse(Boolean.TRUE.equals(
                jdbcTemplate.queryForObject(
                        """
                        SELECT enabled
                        FROM users
                        WHERE username = ?
                        """,
                        Boolean.class,
                        USERNAME
                )
        ));
    }

    @Test
    void shouldRollbackWhenAdministratorRoleIsMissing() {

        jdbcTemplate.update(
                """
                DELETE FROM roles
                WHERE name = 'ROLE_ADMIN'
                """
        );

        try {

            assertThrows(
                    IllegalStateException.class,
                    () -> service.bootstrap(
                            USERNAME,
                            EMAIL,
                            PASSWORD
                    )
            );

            assertEquals(0L, countUsers());

        } finally {

            jdbcTemplate.update(
                    """
                    INSERT INTO roles (
                        name,
                        description
                    )
                    VALUES (
                        'ROLE_ADMIN',
                        'System administrator'
                    )
                    ON CONFLICT (name) DO NOTHING
                    """
            );
        }
    }

    private void createOperator(
            String username,
            String email) {

        Long userId = jdbcTemplate.queryForObject(
                """
                INSERT INTO users (
                    username,
                    email,
                    password_hash,
                    enabled
                )
                VALUES (?, ?, ?, TRUE)
                RETURNING id
                """,
                Long.class,
                username,
                email,
                passwordEncoder.encode(PASSWORD)
        );

        jdbcTemplate.update(
                """
                INSERT INTO user_roles (
                    user_id,
                    role_id
                )
                SELECT ?, id
                FROM roles
                WHERE name = 'ROLE_OPERATOR'
                """,
                userId
        );
    }

    private String findPasswordHash() {

        return jdbcTemplate.queryForObject(
                """
                SELECT password_hash
                FROM users
                WHERE username = ?
                """,
                String.class,
                USERNAME
        );
    }

    private long countUsers() {

        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users",
                Long.class
        );
    }

    private long countAdministrators() {

        return jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM user_roles ur
                JOIN roles r
                    ON r.id = ur.role_id
                WHERE r.name = 'ROLE_ADMIN'
                """,
                Long.class
        );
    }
}
