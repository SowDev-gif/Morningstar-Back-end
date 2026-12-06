package com.morningstar.events.config;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        Jwt jwt,
        Google google,
        List<String> adminEmails,
        String adminPassword,
        BigDecimal commissionPercent,
        String ticketSecret,
        String uploadDir,
        int orderTtlMinutes,
        int verificationTtlHours,
        List<String> corsOrigins,
        Payment payment) {

    public record Jwt(String secret, long expirationMinutes) {}

    public record Google(String clientId) {}

    public record Payment(boolean mockEnabled, String waveSecret, String orangeSecret, String cardSecret) {}

    public boolean isAdminEmail(String email) {
        return adminEmails != null && adminEmails.stream().anyMatch(a -> a.trim().equalsIgnoreCase(email));
    }
}
