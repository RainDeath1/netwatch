
package com.netwatch.security.config;

import jakarta.servlet.DispatcherType;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;

import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
public class SecurityConfiguration {

    private static final String[] READ_ROLES = {
            "ADMIN", "OPERATOR", "VIEWER"
    };

    private static final String[] WRITE_ROLES = {
            "ADMIN", "OPERATOR"
    };

    @Bean
    @Order(1)
    public SecurityFilterChain apiSecurity(
            HttpSecurity http) throws Exception {

        http
                .securityMatcher(
                        "/api/**",
                        "/actuator/**"
                )

                .authorizeHttpRequests(auth -> auth

                        .dispatcherTypeMatchers(
                                DispatcherType.ERROR
                        ).permitAll()

                        // Health check

                        .requestMatchers(
                                HttpMethod.GET,
                                "/actuator/health"
                        ).permitAll()

                        .requestMatchers(
                                "/actuator/**"
                        ).hasRole("ADMIN")

                        // Authentication information

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/auth/me",
                                "/api/auth/csrf"
                        ).hasAnyRole(READ_ROLES)

                        // User management and audit

                        .requestMatchers(
                                "/api/users",
                                "/api/users/**",
                                "/api/audit",
                                "/api/audit/**"
                        ).hasRole("ADMIN")

                        // Notification settings

                        .requestMatchers(
                                "/api/notifications/settings",
                                "/api/notifications/settings/**"
                        ).hasRole("ADMIN")

                        // Notification history

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/notifications/history",
                                "/api/notifications/history/**"
                        ).hasAnyRole(WRITE_ROLES)

                        // SNMP profiles

                        .requestMatchers(
                                "/api/devices/*/snmp-profile"
                        ).hasRole("ADMIN")

                        // Delete operations

                        .requestMatchers(
                                HttpMethod.DELETE,
                                "/api/devices/*",
                                "/api/checks/*",
                                "/api/topology/links/*"
                        ).hasRole("ADMIN")

                        // Read-only operations

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/devices",
                                "/api/devices/**",
                                "/api/checks",
                                "/api/checks/**",
                                "/api/incidents",
                                "/api/incidents/**",
                                "/api/triggers",
                                "/api/triggers/**",
                                "/api/sla/**",
                                "/api/topology",
                                "/api/topology/**"
                        ).hasAnyRole(READ_ROLES)

                        // Create and execute operations

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/devices",
                                "/api/checks",
                                "/api/triggers",
                                "/api/topology/links",
                                "/api/topology/discovery/lldp",
                                "/api/devices/*/metrics/collect",
                                "/api/devices/*/interfaces/discover",
                                "/api/devices/*/system-metrics/collect"
                        ).hasAnyRole(WRITE_ROLES)

                        // Update operations

                        .requestMatchers(
                                HttpMethod.PUT,
                                "/api/devices/*",
                                "/api/checks/*",
                                "/api/checks/*/severity",
                                "/api/triggers/*",
                                "/api/triggers/*/enabled",
                                "/api/topology/links/*"
                        ).hasAnyRole(WRITE_ROLES)

                        .anyRequest().denyAll()
                )

                .httpBasic(Customizer.withDefaults())

                .csrf(Customizer.withDefaults());

        return http.build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain webSecurity(
            HttpSecurity http) throws Exception {

        http
                .authorizeHttpRequests(auth -> auth

                        .dispatcherTypeMatchers(
                                DispatcherType.ERROR
                        ).permitAll()

                        .requestMatchers(
                                "/login",
                                "/favicon.ico",
                                "/css/**",
                                "/js/**",
                                "/images/**"
                        ).permitAll()

                        .requestMatchers(
                                "/swagger-ui.html",
                                "/swagger-ui/**",
                                "/v3/api-docs",
                                "/v3/api-docs/**",
                                "/v3/api-docs.yaml"
                        ).hasRole("ADMIN")

                        .anyRequest().denyAll()
                )

                .formLogin(form -> form
                        .defaultSuccessUrl(
                                "/api/auth/me",
                                true
                        )
                        .permitAll()
                )

                .logout(logout -> logout
                        .logoutSuccessUrl("/login?logout")
                        .permitAll()
                )

                .csrf(Customizer.withDefaults());

        return http.build();
    }
}
