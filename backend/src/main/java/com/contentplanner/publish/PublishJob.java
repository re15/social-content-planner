package com.contentplanner.publish;

import com.contentplanner.config.AppProperties;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Every 30 seconds: publishes due Bluesky posts, emails "time to post" reminders for platforms that
 * are posted by hand, and recovers posts stuck in PUBLISHING after a crash.
 */
@Component
@ConditionalOnProperty(prefix = "app.jobs", name = "enabled", havingValue = "true")
public class PublishJob {

    private static final Logger log = LoggerFactory.getLogger(PublishJob.class);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm 'UTC'")
            .withZone(ZoneOffset.UTC);

    static final String CLAIM_DUE = """
            UPDATE posts SET status = 'PUBLISHING', attempts = attempts + 1, updated_at = now()
            WHERE id IN (SELECT id FROM posts
                         WHERE status = 'SCHEDULED' AND platform = 'BLUESKY' AND scheduled_at <= :now
                           AND owner_id IN (SELECT user_id FROM bluesky_accounts)
                         ORDER BY scheduled_at LIMIT 20
                         FOR UPDATE SKIP LOCKED)
            RETURNING id
            """;

    static final String CLAIM_REMINDERS = """
            UPDATE posts p SET reminded_at = now()
            FROM users u
            WHERE p.id IN (SELECT id FROM posts
                           WHERE status = 'SCHEDULED' AND platform <> 'BLUESKY' AND reminded_at IS NULL
                             AND scheduled_at <= :now
                           LIMIT 200 FOR UPDATE SKIP LOCKED)
              AND u.id = p.owner_id
            RETURNING p.id, p.title, p.platform, p.scheduled_at, u.email, u.display_name, u.email_reminders
            """;

    private final PublishService publisher;
    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final ObjectProvider<JavaMailSender> mailSender;
    private final String mailHost;
    private final String fromAddress;
    private final String publicUrl;

    public PublishJob(PublishService publisher, NamedParameterJdbcTemplate jdbc, TransactionTemplate tx,
            ObjectProvider<JavaMailSender> mailSender, @Value("${spring.mail.host:}") String mailHost,
            AppProperties properties) {
        this.publisher = publisher;
        this.jdbc = jdbc;
        this.tx = tx;
        this.mailSender = mailSender;
        this.mailHost = mailHost;
        this.fromAddress = properties.jobs().reminderFromAddress();
        this.publicUrl = properties.publicUrl();
    }

    @Scheduled(fixedDelayString = "${app.jobs.publish-interval-ms}", initialDelay = 15_000)
    public void run() {
        recoverStuck();
        publishDue(Instant.now());
        remindManual(Instant.now());
    }

    public int publishDue(Instant now) {
        List<Long> claimed = tx.execute(s -> jdbc.queryForList(CLAIM_DUE, Map.of("now", Timestamp.from(now)), Long.class));
        int published = 0;
        for (Long id : claimed == null ? List.<Long>of() : claimed) {
            if (publisher.publishClaimed(id, false) == PublishService.Outcome.PUBLISHED) {
                published++;
            }
        }
        return published;
    }

    /**
     * A post left in PUBLISHING (the app stopped mid-publish) may or may not have reached Bluesky.
     * It is marked failed rather than retried, so it is never posted twice; the user can check and retry.
     */
    public void recoverStuck() {
        int n = jdbc.update("""
                UPDATE posts SET status = 'FAILED',
                       publish_error = 'Publishing was interrupted. Check Bluesky before retrying.'
                WHERE status = 'PUBLISHING' AND updated_at < now() - interval '10 minutes'
                """, Map.of());
        if (n > 0) {
            log.warn("Marked {} interrupted post(s) as failed", n);
        }
    }

    record Due(long id, String title, String platform, Instant at, String email, String name, boolean wantsEmail) {
    }

    /** Claims due manual posts once; emails them grouped per user when SMTP is configured. */
    public int remindManual(Instant now) {
        List<Due> due = tx.execute(s -> jdbc.query(CLAIM_REMINDERS, Map.of("now", Timestamp.from(now)), (rs, i) ->
                new Due(rs.getLong("id"), rs.getString("title"), rs.getString("platform"),
                        rs.getTimestamp("scheduled_at").toInstant(), rs.getString("email"),
                        rs.getString("display_name"), rs.getBoolean("email_reminders"))));
        JavaMailSender sender = mailSender.getIfAvailable();
        if (due == null || due.isEmpty() || sender == null || mailHost == null || mailHost.isBlank()) {
            return 0; // the app still shows "due now" on the dashboard
        }
        Map<String, List<Due>> byUser = new LinkedHashMap<>();
        due.stream().filter(Due::wantsEmail).forEach(d -> byUser.computeIfAbsent(d.email(), k -> new ArrayList<>()).add(d));
        int sent = 0;
        for (var entry : byUser.entrySet()) {
            List<Due> items = entry.getValue();
            try {
                SimpleMailMessage message = new SimpleMailMessage();
                message.setFrom(fromAddress);
                message.setTo(entry.getKey());
                message.setSubject(items.size() == 1 ? "Time to post: " + items.get(0).title()
                        : items.size() + " posts are ready to go out");
                StringBuilder body = new StringBuilder("Hi " + items.get(0).name() + ",\n\nThese are scheduled now:\n\n");
                items.forEach(d -> body.append("• ").append(d.title()).append(" (").append(label(d.platform()))
                        .append(", ").append(WHEN.format(d.at())).append(")\n  ").append(publicUrl).append("/posts/")
                        .append(d.id()).append("\n"));
                body.append("\nOnce posted, click \"Mark as published\" so it counts in your reports.\n");
                message.setText(body.toString());
                sender.send(message);
                sent += items.size();
            } catch (RuntimeException ex) {
                log.warn("Could not email {} reminder(s); will retry: {}", items.size(), ex.getMessage());
                jdbc.update("UPDATE posts SET reminded_at = NULL WHERE id IN (:ids)",
                        Map.of("ids", items.stream().map(Due::id).toList()));
            }
        }
        return sent;
    }

    private static String label(String platform) {
        return platform.charAt(0) + platform.substring(1).toLowerCase();
    }
}
