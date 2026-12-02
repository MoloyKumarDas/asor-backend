package com.asor.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "asor")
public record AppProperties(
        Jwt jwt,
        @DefaultValue BookingRules booking,
        @DefaultValue Storage storage,
        @DefaultValue Cors cors,
        @DefaultValue Admin admin,
        @DefaultValue("http://localhost:8080") String publicBaseUrl) {

    public record Jwt(String secret, @DefaultValue("120") long expirationMinutes) {
    }

    public record BookingRules(
            @DefaultValue("10") int holdMinutes,
            @DefaultValue("8") int maxTicketsPerBooking,
            @DefaultValue("24") int cancellationCutoffHours) {
    }

    public record Storage(@DefaultValue("uploads") String uploadDir) {
    }

    /** Optional first admin, created at startup when both values are set and the email is not used yet. */
    public record Admin(String email, String password) {
    }

    public record Cors(@DefaultValue("http://localhost:4200") List<String> allowedOrigins) {
    }
}
