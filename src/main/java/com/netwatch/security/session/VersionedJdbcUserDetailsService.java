package com.netwatch.security.session;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.core.userdetails.jdbc.JdbcDaoImpl;

import java.util.Arrays;

/** Uses NetWatch's fixed users/roles schema. JdbcDaoImpl supplies the DataSource lifecycle. */
public final class VersionedJdbcUserDetailsService extends JdbcDaoImpl {

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        return getJdbcTemplate().query("""
                SELECT u.id, u.username, u.password_hash, u.enabled, u.security_version,
                       string_agg(r.name, ',' ORDER BY r.name) AS role_names
                FROM users u
                JOIN user_roles ur ON ur.user_id = u.id
                JOIN roles r ON r.id = ur.role_id
                WHERE u.username = ?
                GROUP BY u.id, u.username, u.password_hash, u.enabled, u.security_version
                """, (rs, rowNum) -> new VersionedUser(
                rs.getLong("id"),
                rs.getLong("security_version"),
                rs.getString("username"),
                rs.getString("password_hash"),
                rs.getBoolean("enabled"),
                Arrays.stream(rs.getString("role_names").split(","))
                        .map(SimpleGrantedAuthority::new).toList()), username)
                .stream().findFirst()
                .orElseThrow(() -> new UsernameNotFoundException("User not found or has no roles"));
    }
}
