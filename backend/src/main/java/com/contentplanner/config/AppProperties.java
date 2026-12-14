package com.contentplanner.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, Cors cors, Demo demo, String publicUrl, String tokenEncryptionKey,
        Bluesky bluesky, Jobs jobs, Storage storage) {

    public record Jwt(String secret, long expiryMinutes) {
    }

    public record Cors(List<String> allowedOrigins) {
    }

    public record Demo(boolean enabled) {
    }

    public record Bluesky(String serviceUrl, String appviewUrl) {
    }

    public record Jobs(boolean enabled, long publishIntervalMs, long metricsIntervalMs, String reminderFromAddress) {
    }

    public record Storage(String provider, String localDir, String supabaseUrl, String supabaseKey,
            String supabaseBucket, long urlTtlMinutes) {
    }
}
