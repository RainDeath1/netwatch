package com.netwatch;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.SpringApplication;
import com.netwatch.common.ExecutionLimits;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@EnableConfigurationProperties(ExecutionLimits.class)
public class NetwatchApplication {

	public static void main(String[] args) {
		SpringApplication.run(NetwatchApplication.class, args);
	}

}
