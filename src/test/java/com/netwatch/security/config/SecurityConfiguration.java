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
import com.netwatch.security.session.SessionVersionFilter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.context.SecurityContextHolderFilter;        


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
            HttpSecurity http, JdbcTemplate jdbcTemplate) throws Exception {        

        http.addFilterAfter(
                new SessionVersionFilter(jdbcTemplate),
                SecurityContextHolderFilter.class
        );

        http
                .securityMatcher(
                        "/api/**",
                        "/actuator/**"
                )

                .authorizeHttpRequests(auth -> auth

                        .dispatcherTypeMatchers(
                                DispatcherType.ERROR
                        ).permitAll()


                        .requestMatchers(
                                HttpMethod.GET,
                                "/actuator/health"
                        ).permitAll()

                        .requestMatchers(
                                "/actuator/**"
                        ).hasRole("ADMIN")


                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/auth/me",
                                "/api/auth/csrf"
                        ).hasAnyRole(READ_ROLES)


                        .requestMatchers(HttpMethod.PUT, "/api/auth/password").hasAnyRole(READ_ROLES)

                        .requestMatchers(
                                "/api/users",
                                "/api/users/**",
                                "/api/audit",
                                "/api/audit/**"
                        ).hasRole("ADMIN")


                        .requestMatchers(
                                "/api/notifications/settings",
                                "/api/notifications/settings/**"
                        ).hasRole("ADMIN")


                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/notifications/history",
                                "/api/notifications/history/**"
                        ).hasAnyRole(WRITE_ROLES)


                        .requestMatchers(
                                "/api/devices/*/snmp-profile"
                        ).hasRole("ADMIN")



                        .requestMatchers(
                                HttpMethod.DELETE,
                                "/api/devices/*",
                                "/api/checks/*",
                                "/api/topology/links/*",
                                "/api/topology/maps/*"
                        ).hasRole("ADMIN")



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
                                "/api/reports/*",
                                "/api/topology",
                                "/api/topology/**"
                        ).hasAnyRole(READ_ROLES)


                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/devices",
                                "/api/checks",
                                "/api/triggers",
                                "/api/topology/links",
                                "/api/topology/maps",
                                "/api/topology/discovery/lldp",
                                "/api/devices/*/metrics/collect",
                                "/api/devices/*/interfaces/discover",
                                "/api/devices/*/system-metrics/collect"
                        ).hasAnyRole(WRITE_ROLES)

                        .requestMatchers(
                                HttpMethod.PUT,
                                "/api/devices/*",
                                "/api/checks/*",
                                "/api/checks/*/severity",
                                "/api/triggers/*",
                                "/api/triggers/*/enabled",
                                "/api/topology/links/*",
                                "/api/topology/maps/*"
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
            HttpSecurity http, JdbcTemplate jdbcTemplate) throws Exception {        

        http.addFilterAfter(
                new SessionVersionFilter(jdbcTemplate),
                SecurityContextHolderFilter.class
        );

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
                                HttpMethod.GET,
                                "/",
                                "/account",
                                "/dashboard",
                                "/devices",
                                "/checks",
                                "/incidents",
                                "/triggers",
                                "/metrics",
                                "/sla",
                                "/reports",
                                "/topology"
                        )
                        .hasAnyRole("ADMIN", "OPERATOR", "VIEWER")

                        .requestMatchers(HttpMethod.GET, "/users").hasRole("ADMIN")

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
                        .loginPage("/login")
                        .loginProcessingUrl("/login")
                        .defaultSuccessUrl("/dashboard", true)
                        .failureUrl("/login?error")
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
