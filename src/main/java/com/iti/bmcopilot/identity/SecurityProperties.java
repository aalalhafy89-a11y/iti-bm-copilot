package com.iti.bmcopilot.identity;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "copilot.security")
public record SecurityProperties(String jwtSecret, long tokenTtlMinutes, String demoPassword) {
}
