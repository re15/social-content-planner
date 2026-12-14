package com.contentplanner.metrics;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "metric_snapshots")
@Getter
@Setter
@NoArgsConstructor
public class MetricSnapshot {

    public static final String BLUESKY = "BLUESKY";
    public static final String MANUAL = "MANUAL";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "post_id", nullable = false)
    private Long postId;

    @Column(name = "captured_at", nullable = false)
    private Instant capturedAt;

    private int likes;
    private int reposts;
    private int replies;
    private int quotes;
    private Integer impressions;

    @Column(nullable = false)
    private String source;

    public MetricSnapshot(Long postId, Instant capturedAt, int likes, int reposts, int replies, int quotes,
            Integer impressions, String source) {
        this.postId = postId;
        this.capturedAt = capturedAt;
        this.likes = likes;
        this.reposts = reposts;
        this.replies = replies;
        this.quotes = quotes;
        this.impressions = impressions;
        this.source = source;
    }

    public int engagement() {
        return likes + reposts + replies + quotes;
    }
}
