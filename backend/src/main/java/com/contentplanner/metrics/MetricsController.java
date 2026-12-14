package com.contentplanner.metrics;

import com.contentplanner.auth.AuthUtils;
import com.contentplanner.bluesky.BlueskyClient;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Metrics")
public class MetricsController {

    private final MetricsService metrics;

    public MetricsController(MetricsService metrics) {
        this.metrics = metrics;
    }

    @PostMapping("/api/metrics/refresh")
    @Operation(summary = "Fetch the latest Bluesky numbers for your posts from the last 30 days")
    public Map<String, Integer> refresh(@AuthenticationPrincipal Jwt jwt) {
        try {
            return Map.of("updated", metrics.refreshBluesky(AuthUtils.userId(jwt)));
        } catch (BlueskyClient.BlueskyException e) {
            throw BlueskyClient.asApiError(e);
        }
    }
}
