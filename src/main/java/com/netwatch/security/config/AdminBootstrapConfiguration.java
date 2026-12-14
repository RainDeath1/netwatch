
package com.netwatch.security.config;

import com.netwatch.security.service.AdminBootstrapService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration
public class AdminBootstrapConfiguration {

    private static final Logger log =
            LoggerFactory.getLogger(
                    AdminBootstrapConfiguration.class
            );

    @Bean
    @ConditionalOnProperty(
            prefix = "netwatch.security.bootstrap",
            name = "enabled",
            havingValue = "true",
            matchIfMissing = false
    )
    public ApplicationRunner adminBootstrapRunner(
            AdminBootstrapService service,
            Environment environment) {

        return args -> {

            var result = service.bootstrap(
                    environment.getProperty(
                            "netwatch.security.bootstrap.username"
                    ),
                    environment.getProperty(
                            "netwatch.security.bootstrap.email"
                    ),
                    environment.getProperty(
                            "netwatch.security.bootstrap.password"
                    )
            );

            switch (result) {

                case CREATED -> log.info(
                        "Initial NetWatch administrator created"
                );

                case ALREADY_EXISTS -> log.info(
                        "Administrator already exists; bootstrap skipped"
                );
            }
        };
    }
}
