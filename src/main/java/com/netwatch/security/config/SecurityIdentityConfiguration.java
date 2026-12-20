
package com.netwatch.security.config;

import com.netwatch.security.session.VersionedJdbcUserDetailsService;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.jdbc.JdbcDaoImpl;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import javax.sql.DataSource;

@Configuration
public class SecurityIdentityConfiguration {

    @Bean
    public PasswordEncoder passwordEncoder() {

        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public UserDetailsService userDetailsService(
            DataSource dataSource) {

        JdbcDaoImpl service =
                new VersionedJdbcUserDetailsService();

        service.setDataSource(dataSource);

        service.setUsersByUsernameQuery(
                """
                SELECT
                    username,
                    password_hash,
                    enabled
                FROM users
                WHERE username = ?
                """
        );

        service.setAuthoritiesByUsernameQuery(
                """
                SELECT
                    u.username,
                    r.name
                FROM users u
                JOIN user_roles ur
                    ON ur.user_id = u.id
                JOIN roles r
                    ON r.id = ur.role_id
                WHERE u.username = ?
                """
        );

        service.setRolePrefix("");

        return service;
    }
}
