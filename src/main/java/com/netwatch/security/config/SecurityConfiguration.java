package com.netwatch.security.config;

import jakarta.servlet.DispatcherType;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import com.netwatch.audit.AuditFilter;
import org.springframework.security.web.csrf.CsrfFilter;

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

        http.addFilterBefore(new AuditFilter(jdbcTemplate), CsrfFilter.class);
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

        http.addFilterBefore(new AuditFilter(jdbcTemplate), CsrfFilter.class);
        http.addFilterAfter(
                new SessionVersionFilter(jdbcTemplate),
                SecurityContextHolderFilter.class
        );

        org.apache.commons.logging.LogFactory.getLog(SecurityConfiguration.class)
                .info("NetWatch logout 21.0.2 enabled");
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

                        .requestMatchers(HttpMethod.GET, "/notifications").hasAnyRole(WRITE_ROLES)
                        .requestMatchers(HttpMethod.GET, "/users", "/audit").hasRole("ADMIN")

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

                .exceptionHandling(errors -> errors.accessDeniedHandler((req, res, error) -> {
                    if (!(error instanceof CsrfException) || !"POST".equals(req.getMethod())
                            || !req.getRequestURI().equals(req.getContextPath() + "/logout")) {
                        new AccessDeniedHandlerImpl().handle(req, res, error);
                        return;
                    }
                    res.setHeader("X-NetWatch-Logout", "csrf");
                    var actor = SecurityContextHolder.getContext().getAuthentication();
                    if (actor == null || !actor.isAuthenticated() || actor instanceof AnonymousAuthenticationToken) {
                        // The old form belongs to a session that has already ended.
                        res.sendRedirect(req.getContextPath() + "/login?expired");
                        return;
                    }
                    // Never terminate a live session with a missing or stale token.
                    res.setStatus(403);
                    res.setContentType("text/html;charset=UTF-8");
                    res.setHeader("Cache-Control", "no-store");
                    res.getWriter().write("""
                        <!doctype html><html lang="ru"><meta charset="utf-8">
                        <meta name="viewport" content="width=device-width, initial-scale=1">
                        <title>NetWatch — Выход не выполнен</title>
                        <body style="background:#0b1422;color:#eaf2ff;font:16px/1.6 system-ui;margin:12vh auto;max-width:32em;padding:20px">
                        <strong style="color:#53c9ff">NetWatch</strong>
                        <h1>Выход не выполнен</h1>
                        <p>Форма устарела. Сеанс ещё активен. Откройте главную страницу и снова нажмите «Выйти».</p>
                        <a style="color:#53c9ff" href="./dashboard">Открыть главную страницу</a>
                        </body></html>
                        """);
                }))
                .csrf(Customizer.withDefaults());

        return http.build();
    }
}
