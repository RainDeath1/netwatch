
package com.netwatch.security.integration;

import com.netwatch.security.config.SecurityIdentityConfiguration;

import org.flywaydb.core.Flyway;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class SecurityIdentityIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_security_test")
                    .withUsername("test")
                    .withPassword("test");

    private static final String PASSWORD =
            "NetWatch-Test-2026!";

    private static JdbcTemplate jdbcTemplate;

    private static PasswordEncoder passwordEncoder;

    private static UserDetailsService userDetailsService;

    private static DaoAuthenticationProvider provider;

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

        var configuration =
                new SecurityIdentityConfiguration();

        passwordEncoder =
                configuration.passwordEncoder();

        userDetailsService =
                configuration.userDetailsService(dataSource);

        provider = new DaoAuthenticationProvider(
                userDetailsService
        );

        provider.setPasswordEncoder(passwordEncoder);
    }

    @Test
    void shouldHashPasswordUsingBcrypt() {

        String hash = passwordEncoder.encode(PASSWORD);

        assertNotEquals(PASSWORD, hash);

        assertTrue(
                passwordEncoder.matches(PASSWORD, hash)
        );

        assertFalse(
                passwordEncoder.matches("wrong-password", hash)
        );

        assertNotEquals(
                hash,
                passwordEncoder.encode(PASSWORD)
        );
    }

    @Test
    void shouldAuthenticateAdministrator() {

        String username = createUser(
                true,
                "ROLE_ADMIN"
        );

        var authentication = provider.authenticate(
                UsernamePasswordAuthenticationToken
                        .unauthenticated(username, PASSWORD)
        );

        assertTrue(authentication.isAuthenticated());

        assertEquals(username, authentication.getName());

        assertTrue(
                authentication.getAuthorities()
                        .stream()
                        .map(GrantedAuthority::getAuthority)
                        .anyMatch("ROLE_ADMIN"::equals)
        );
    }

    @Test
    void shouldRejectIncorrectPassword() {

        String username = createUser(
                true,
                "ROLE_OPERATOR"
        );

        assertThrows(
                BadCredentialsException.class,
                () -> provider.authenticate(
                        UsernamePasswordAuthenticationToken
                                .unauthenticated(
                                        username,
                                        "incorrect-password"
                                )
                )
        );
    }

    @Test
    void shouldRejectDisabledUser() {

        String username = createUser(
                false,
                "ROLE_ADMIN"
        );

        assertThrows(
                DisabledException.class,
                () -> provider.authenticate(
                        UsernamePasswordAuthenticationToken
                                .unauthenticated(
                                        username,
                                        PASSWORD
                                )
                )
        );
    }

    @Test
    void shouldRejectUnknownUser() {

        assertThrows(
                BadCredentialsException.class,
                () -> provider.authenticate(
                        UsernamePasswordAuthenticationToken
                                .unauthenticated(
                                        "unknown-user",
                                        PASSWORD
                                )
                )
        );
    }

    @Test
    void shouldLoadMultipleUserRoles() {

        String username = createUser(
                true,
                "ROLE_OPERATOR",
                "ROLE_VIEWER"
        );

        var user = userDetailsService
                .loadUserByUsername(username);

        var authorities = user.getAuthorities()
                .stream()
                .map(GrantedAuthority::getAuthority)
                .toList();

        assertEquals(2, authorities.size());

        assertTrue(
                authorities.contains("ROLE_OPERATOR")
        );

        assertTrue(
                authorities.contains("ROLE_VIEWER")
        );
    }

    @Test
    void shouldRejectUserWithoutRoles() {

        String username = createUser(true);

        assertThrows(
                UsernameNotFoundException.class,
                () -> userDetailsService
                        .loadUserByUsername(username)
        );
    }

    @Test
    void shouldLoadViewerWithoutAdministratorPrivileges() {

        String username = createUser(
                true,
                "ROLE_VIEWER"
        );

        var user = userDetailsService
                .loadUserByUsername(username);

        var authorities = user.getAuthorities()
                .stream()
                .map(GrantedAuthority::getAuthority)
                .toList();

        assertEquals(1, authorities.size());

        assertTrue(
                authorities.contains("ROLE_VIEWER")
        );

        assertFalse(
                authorities.contains("ROLE_ADMIN")
        );
    }

    private String createUser(
            boolean enabled,
            String... roles) {

        String username =
                "test-" + UUID.randomUUID();

        Long userId = jdbcTemplate.queryForObject(
                """
                INSERT INTO users (
                    username,
                    email,
                    password_hash,
                    full_name,
                    enabled
                )
                VALUES (?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                username,
                username + "@example.test",
                passwordEncoder.encode(PASSWORD),
                "NetWatch Test User",
                enabled
        );

        for (String role : roles) {

            jdbcTemplate.update(
                    """
                    INSERT INTO user_roles (
                        user_id,
                        role_id
                    )
                    SELECT ?, id
                    FROM roles
                    WHERE name = ?
                    """,
                    userId,
                    role
            );
        }

        return username;
    }
}
