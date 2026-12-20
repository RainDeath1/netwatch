package com.netwatch.security.user;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

@Service
public class UserManagementService {

    private static final String ADMIN = "ROLE_ADMIN";
    private static final Set<String> ALLOWED_ROLES = Set.of(
            ADMIN, "ROLE_OPERATOR", "ROLE_VIEWER");

    private static final String SELECT_USERS = """
            SELECT u.id, u.username, u.email, u.full_name, u.enabled,
                   COALESCE(string_agg(r.name, ',' ORDER BY r.name), '') AS role_names
            FROM users u
            LEFT JOIN user_roles ur ON ur.user_id = u.id
            LEFT JOIN roles r ON r.id = ur.role_id
            """;

    private static final String GROUP_USERS = """
            GROUP BY u.id, u.username, u.email, u.full_name, u.enabled
            """;

    private static final RowMapper<UserResponse> ROW_MAPPER = (rs, rowNum) -> {
        String roles = rs.getString("role_names");
        return new UserResponse(
                rs.getLong("id"), rs.getString("username"),
                rs.getString("email"), rs.getString("full_name"),
                rs.getBoolean("enabled"),
                roles.isBlank() ? List.of() : List.of(roles.split(",")));
    };

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;

    public UserManagementService(JdbcTemplate jdbcTemplate,
                                 PasswordEncoder passwordEncoder) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public List<UserResponse> findAll() {
        return jdbcTemplate.query(SELECT_USERS + GROUP_USERS + " ORDER BY u.id", ROW_MAPPER);
    }

    @Transactional(readOnly = true)
    public UserResponse findById(Long id) {
        return jdbcTemplate.query(SELECT_USERS + " WHERE u.id = ? " + GROUP_USERS,
                        ROW_MAPPER, id)
                .stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "User not found with id: " + id));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public UserResponse create(CreateUserRequest request) {
        if (request == null) throw badRequest("Request must not be empty");
        if (request.username() == null || !request.username().matches("[A-Za-z0-9_.-]{3,100}")) {
            throw badRequest("Username must contain 3-100 valid characters");
        }
        validateProfile(request.email(), request.fullName());
        validatePassword(request.password());
        validateRole(request.role());
        String hash = passwordEncoder.encode(request.password());
        lockUsers();
        Boolean exists = jdbcTemplate.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM users WHERE username = ? OR email = ?)
                """, Boolean.class, request.username(), request.email());
        if (Boolean.TRUE.equals(exists)) throw conflict("Username or email already exists");
        Long id = jdbcTemplate.queryForObject("""
                INSERT INTO users (username, email, password_hash, full_name, enabled)
                VALUES (?, ?, ?, ?, TRUE) RETURNING id
                """, Long.class, request.username(), request.email(), hash, request.fullName().strip());
        assignRole(id, request.role());
        return findById(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public UserResponse update(Long id, UpdateUserRequest request) {
        if (request == null) throw badRequest("Request must not be empty");
        validateProfile(request.email(), request.fullName());
        lockUsers();
        findById(id);
        Boolean exists = jdbcTemplate.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM users WHERE email = ? AND id <> ?)
                """, Boolean.class, request.email(), id);
        if (Boolean.TRUE.equals(exists)) throw conflict("Email already exists");
        jdbcTemplate.update("""
                UPDATE users SET email = ?, full_name = ?, updated_at = CURRENT_TIMESTAMP
                WHERE id = ?
                """, request.email(), request.fullName().strip(), id);
        return findById(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public UserResponse updateRole(Long id, UpdateUserRoleRequest request) {
        if (request == null) throw badRequest("Request must not be empty");
        validateRole(request.role());
        lockUsers();
        UserResponse current = findById(id);
        if (!ADMIN.equals(request.role())) protectLastAdmin(current);
        if (current.roles().equals(List.of(request.role()))) return current;
        jdbcTemplate.update("DELETE FROM user_roles WHERE user_id = ?", id);
        assignRole(id, request.role());
        jdbcTemplate.update("UPDATE users SET security_version = security_version + 1, updated_at = CURRENT_TIMESTAMP WHERE id = ?", id);
        return findById(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public UserResponse updateEnabled(Long id, UpdateUserEnabledRequest request) {
        if (request == null || request.enabled() == null) {
            throw badRequest("Enabled flag is required");
        }
        lockUsers();
        UserResponse current = findById(id);
        if (!request.enabled()) protectLastAdmin(current);
        if (current.enabled() == request.enabled()) return current;
        jdbcTemplate.update("""
                UPDATE users SET enabled = ?, security_version = security_version + 1, updated_at = CURRENT_TIMESTAMP WHERE id = ?
                """, request.enabled(), id);
        return findById(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updatePassword(Long id, UpdateUserPasswordRequest request) {
        if (request == null) throw badRequest("Request must not be empty");
        validatePassword(request.password());
        String hash = passwordEncoder.encode(request.password());
        lockUsers();
        findById(id);
        jdbcTemplate.update("""
                UPDATE users SET password_hash = ?, security_version = security_version + 1, updated_at = CURRENT_TIMESTAMP WHERE id = ?
                """, hash, id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void changeOwnPassword(String username, String currentPassword, String newPassword) {
        validatePassword(newPassword);
        String hash = jdbcTemplate.query(
                "SELECT password_hash FROM users WHERE username = ? AND enabled",
                (rs, row) -> rs.getString(1), username).stream().findFirst().orElse(null);
        if (hash == null || currentPassword == null || currentPassword.getBytes(StandardCharsets.UTF_8).length > 72
                || !passwordEncoder.matches(currentPassword, hash)) {
            throw badRequest("Incorrect current password");
        }
        if (currentPassword.equals(newPassword)) throw badRequest("Password must change");
        String replacement = passwordEncoder.encode(newPassword);
        // Do the expensive hashing before taking the lock. A concurrent reset wins.
        lockUsers();
        int changed = jdbcTemplate.update("""
                UPDATE users SET password_hash = ?, security_version = security_version + 1,
                                 updated_at = CURRENT_TIMESTAMP
                WHERE username = ? AND enabled AND password_hash = ?
                """, replacement, username, hash);
        if (changed != 1) throw conflict("Account changed");
    }

    private void lockUsers() {
        // Shared protocol with AdminBootstrapService and all user mutations in this service.
        jdbcTemplate.execute("LOCK TABLE users IN SHARE ROW EXCLUSIVE MODE");
    }

    private void protectLastAdmin(UserResponse current) {
        if (!current.enabled() || !current.roles().contains(ADMIN)) return;
        Boolean anotherAdmin = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM users u
                    JOIN user_roles ur ON ur.user_id = u.id
                    JOIN roles r ON r.id = ur.role_id
                    WHERE u.enabled = TRUE AND r.name = 'ROLE_ADMIN' AND u.id <> ?
                )
                """, Boolean.class, current.id());
        if (!Boolean.TRUE.equals(anotherAdmin)) {
            throw conflict("Cannot remove the last active administrator");
        }
    }

    private void assignRole(Long id, String role) {
        int count = jdbcTemplate.update("""
                INSERT INTO user_roles (user_id, role_id)
                SELECT ?, id FROM roles WHERE name = ?
                """, id, role);
        if (count != 1) throw new IllegalStateException("Required security role is missing");
    }

    private void validateProfile(String email, String fullName) {
        if (email == null || email.length() > 255 || email.indexOf('\0') >= 0
                || !email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
            throw badRequest("Invalid email address");
        }
        if (fullName == null || fullName.isBlank() || fullName.strip().length() > 150
                || fullName.indexOf('\0') >= 0) {
            throw badRequest("Invalid full name");
        }
    }

    private void validatePassword(String password) {
        if (password == null || password.isBlank() || password.length() < 12
                || password.indexOf('\0') >= 0
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw badRequest("Password must contain at least 12 characters and no more than 72 UTF-8 bytes");
        }
    }

    private void validateRole(String role) {
        if (role == null || !ALLOWED_ROLES.contains(role)) throw badRequest("Invalid user role");
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
