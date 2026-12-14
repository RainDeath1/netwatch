
package com.netwatch.security.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

@Service
public class AdminBootstrapService {

    private final JdbcTemplate jdbcTemplate;

    private final PasswordEncoder passwordEncoder;

    private final TransactionTemplate transactionTemplate;

    public AdminBootstrapService(
            JdbcTemplate jdbcTemplate,
            PasswordEncoder passwordEncoder,
            PlatformTransactionManager transactionManager) {

        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;

        this.transactionTemplate =
                new TransactionTemplate(transactionManager);
    }

    public Result bootstrap(
            String username,
            String email,
            String password) {

        return Objects.requireNonNull(
                transactionTemplate.execute(status ->
                        createAdministrator(
                                username,
                                email,
                                password
                        )
                )
        );
    }

    private Result createAdministrator(
            String username,
            String email,
            String password) {

        jdbcTemplate.execute(
                """
                LOCK TABLE users
                IN SHARE ROW EXCLUSIVE MODE
                """
        );

        if (administratorExists()) {

            return Result.ALREADY_EXISTS;
        }

        validate(username, email, password);

        if (userExists(username, email)) {

            throw new IllegalStateException(
                    "Bootstrap username or email is already in use"
            );
        }

        String passwordHash =
                passwordEncoder.encode(password);

        Long userId = jdbcTemplate.queryForObject(
                """
                INSERT INTO users (
                    username,
                    email,
                    password_hash,
                    full_name,
                    enabled
                )
                VALUES (?, ?, ?, ?, TRUE)
                RETURNING id
                """,
                Long.class,
                username,
                email,
                passwordHash,
                "NetWatch Administrator"
        );

        int assignedRoles = jdbcTemplate.update(
                """
                INSERT INTO user_roles (
                    user_id,
                    role_id
                )
                SELECT ?, id
                FROM roles
                WHERE name = 'ROLE_ADMIN'
                """,
                userId
        );

        if (assignedRoles != 1) {

            throw new IllegalStateException(
                    "Administrator role is missing"
            );
        }

        return Result.CREATED;
    }

    private boolean administratorExists() {

        return Boolean.TRUE.equals(
                jdbcTemplate.queryForObject(
                        """
                        SELECT EXISTS (
                            SELECT 1
                            FROM user_roles ur
                            JOIN roles r
                                ON r.id = ur.role_id
                            WHERE r.name = 'ROLE_ADMIN'
                        )
                        """,
                        Boolean.class
                )
        );
    }

    private boolean userExists(
            String username,
            String email) {

        return Boolean.TRUE.equals(
                jdbcTemplate.queryForObject(
                        """
                        SELECT EXISTS (
                            SELECT 1
                            FROM users
                            WHERE username = ?
                               OR email = ?
                        )
                        """,
                        Boolean.class,
                        username,
                        email
                )
        );
    }

    private void validate(
            String username,
            String email,
            String password) {

        if (username == null
                || !username.matches(
                "[A-Za-z0-9_.-]{3,100}")) {

            throw new IllegalArgumentException(
                    "Invalid bootstrap administrator username"
            );
        }

        if (email == null
                || email.length() > 255
                || !email.matches(
                "^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {

            throw new IllegalArgumentException(
                    "Invalid bootstrap administrator email"
            );
        }

        if (password == null
                || password.isBlank()
                || password.length() < 12
                || password.indexOf('\0') >= 0
                || password.getBytes(
                StandardCharsets.UTF_8
        ).length > 72) {

            throw new IllegalArgumentException(
                    "Invalid bootstrap administrator password"
            );
        }
    }

    public enum Result {

        CREATED,

        ALREADY_EXISTS
    }
}
