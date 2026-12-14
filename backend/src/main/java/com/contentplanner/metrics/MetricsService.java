package com.contentplanner.metrics;

import com.contentplanner.bluesky.BlueskyClient;
import com.contentplanner.bluesky.BlueskyClient.Counts;
import com.contentplanner.post.Post;
import com.contentplanner.post.PostStatus;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Engagement numbers. Bluesky counts are read from the public AppView in batches of 25; other
 * platforms are entered by hand. A snapshot is stored only when numbers change (or daily), so the
 * history stays small but still shows how a post grew.
 */
@Service
public class MetricsService {

    /** Posts are followed for this long after publishing; after that numbers rarely move. */
    static final Duration TRACK_FOR = Duration.ofDays(30);
    private static final Logger log = LoggerFactory.getLogger(MetricsService.class);

    private final MetricSnapshotRepository snapshots;
    private final BlueskyClient bluesky;
    private final NamedParameterJdbcTemplate jdbc;

    public MetricsService(MetricSnapshotRepository snapshots, BlueskyClient bluesky, NamedParameterJdbcTemplate jdbc) {
        this.snapshots = snapshots;
        this.bluesky = bluesky;
        this.jdbc = jdbc;
    }

    public record Manual(int likes, int reposts, int replies, int quotes, Integer impressions) {
    }

    @Transactional
    public MetricSnapshot recordManual(Post post, Manual m) {
        return snapshots.save(new MetricSnapshot(post.getId(), Instant.now(), m.likes(), m.reposts(), m.replies(),
                m.quotes(), m.impressions(), MetricSnapshot.MANUAL));
    }

    @Transactional(readOnly = true)
    public List<MetricSnapshot> history(Long postId) {
        return snapshots.findByPostIdOrderByCapturedAtAsc(postId);
    }

    @Transactional(readOnly = true)
    public Map<Long, MetricSnapshot> latest(Collection<Long> postIds) {
        Map<Long, MetricSnapshot> out = new HashMap<>();
        if (!postIds.isEmpty()) {
            snapshots.latestFor(postIds).forEach(s -> out.put(s.getPostId(), s));
        }
        return out;
    }

    /** Refreshes Bluesky numbers for recently published posts, optionally for one user only. */
    @Transactional
    public int refreshBluesky(Long ownerIdOrNull) {
        MapSqlParameterSource params = new MapSqlParameterSource("since", Timestamp.from(Instant.now().minus(TRACK_FOR)))
                .addValue("owner", ownerIdOrNull);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, external_uri FROM posts
                WHERE platform = 'BLUESKY' AND status = 'PUBLISHED' AND external_uri IS NOT NULL
                  AND published_at >= :since AND (CAST(:owner AS BIGINT) IS NULL OR owner_id = :owner)
                """, params);
        if (rows.isEmpty()) {
            return 0;
        }
        Map<String, Long> byUri = new HashMap<>();
        rows.forEach(r -> byUri.put((String) r.get("external_uri"), ((Number) r.get("id")).longValue()));
        Map<String, Counts> counts = bluesky.counts(List.copyOf(byUri.keySet()));
        Map<Long, MetricSnapshot> previous = latest(byUri.values());
        Instant now = Instant.now();
        int stored = 0;
        for (var entry : counts.entrySet()) {
            Long postId = byUri.get(entry.getKey());
            if (postId == null) {
                continue;
            }
            Counts c = entry.getValue();
            MetricSnapshot last = previous.get(postId);
            boolean changed = last == null || last.getLikes() != c.likes() || last.getReposts() != c.reposts()
                    || last.getReplies() != c.replies() || last.getQuotes() != c.quotes();
            boolean stale = last == null || last.getCapturedAt().isBefore(now.minus(Duration.ofHours(24)));
            if (changed || stale) {
                snapshots.save(new MetricSnapshot(postId, now, c.likes(), c.reposts(), c.replies(), c.quotes(), null,
                        MetricSnapshot.BLUESKY));
                stored++;
            }
        }
        log.info("Bluesky metrics: {} posts checked, {} snapshots stored", counts.size(), stored);
        return stored;
    }

    public static boolean trackable(Post p) {
        return p.getStatus() == PostStatus.PUBLISHED;
    }
}
