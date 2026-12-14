package com.contentplanner.metrics;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "app.jobs", name = "enabled", havingValue = "true")
public class MetricsJob {

    private static final Logger log = LoggerFactory.getLogger(MetricsJob.class);

    private final MetricsService metrics;

    public MetricsJob(MetricsService metrics) {
        this.metrics = metrics;
    }

    @Scheduled(fixedDelayString = "${app.jobs.metrics-interval-ms}", initialDelay = 60_000)
    public void run() {
        try {
            metrics.refreshBluesky(null);
        } catch (RuntimeException e) {
            log.warn("Metrics refresh failed; will try again later: {}", e.getMessage());
        }
    }
}
