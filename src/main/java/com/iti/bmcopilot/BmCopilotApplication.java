package com.iti.bmcopilot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Internal Banking Operations Copilot.
 * Training project: synthetic data only, no connection to any real banking system.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class BmCopilotApplication {
    public static void main(String[] args) {
        SpringApplication.run(BmCopilotApplication.class, args);
    }
}
