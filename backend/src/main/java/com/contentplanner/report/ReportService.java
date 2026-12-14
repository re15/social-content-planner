package com.contentplanner.report;

import com.contentplanner.post.Platform;
import com.contentplanner.report.ReportDtos.Day;
import com.contentplanner.report.ReportDtos.Group;
import com.contentplanner.report.ReportDtos.Overview;
import com.contentplanner.report.ReportDtos.Period;
import com.contentplanner.report.ReportDtos.Report;
import com.contentplanner.report.ReportDtos.TopPost;
import com.contentplanner.report.ReportDtos.Totals;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Weekly and monthly performance reports, computed in SQL from each published post and its
 * <b>latest</b> metric snapshot (DISTINCT ON). Days are calendar days in the user's time zone.
 */
@Service
public class ReportService {

    /** Published posts in [from, to) joined with their latest numbers. :zone is the user's IANA zone. */
    private static final String PUBLISHED = """
            WITH latest AS (
                SELECT DISTINCT ON (post_id) post_id, likes, reposts, replies, quotes
                FROM metric_snapshots ORDER BY post_id, captured_at DESC, id DESC
            ), published AS (
                SELECT p.id, p.title, p.platform, p.category, p.published_at, p.external_url,
                       (p.published_at AT TIME ZONE :zone)::date AS day,
                       coalesce(l.likes, 0) AS likes, coalesce(l.reposts, 0) AS reposts,
                       coalesce(l.replies, 0) AS replies, coalesce(l.quotes, 0) AS quotes,
                       coalesce(l.likes + l.reposts + l.replies + l.quotes, 0) AS engagement
                FROM posts p LEFT JOIN latest l ON l.post_id = p.id
                WHERE p.owner_id = :owner AND p.status = 'PUBLISHED'
                  AND p.published_at >= :from AND p.published_at < :to
            )
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public ReportService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** First day (inclusive) and last day (exclusive) of the week (Mon–Sun) or month containing the date. */
    static LocalDate[] range(Period period, LocalDate anchor) {
        if (period == Period.WEEK) {
            LocalDate start = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            return new LocalDate[] {start, start.plusWeeks(1)};
        }
        LocalDate start = anchor.withDayOfMonth(1);
        return new LocalDate[] {start, start.plusMonths(1)};
    }

    @Transactional(readOnly = true)
    public Report report(Long ownerId, Period period, LocalDate anchor, ZoneId zone) {
        LocalDate[] r = range(period, anchor);
        LocalDate[] prev = range(period, period == Period.WEEK ? r[0].minusWeeks(1) : r[0].minusMonths(1));
        // A period still in progress is compared with the same number of days of the previous one.
        LocalDate today = LocalDate.now(zone);
        boolean partial = !today.isBefore(r[0]) && today.isBefore(r[1]);
        if (partial) {
            long elapsed = java.time.temporal.ChronoUnit.DAYS.between(r[0], today) + 1;
            prev[1] = prev[0].plusDays(Math.min(elapsed, java.time.temporal.ChronoUnit.DAYS.between(prev[0], prev[1])));
        }
        MapSqlParameterSource p = params(ownerId, zone, r[0], r[1]);

        List<Group> byPlatform = groups(p, "platform");
        List<Group> byCategory = groups(p, "coalesce(category, 'Uncategorised')");
        List<Group> byWeekday = jdbc.query(PUBLISHED + """
                SELECT extract(isodow FROM day)::int AS key, count(*) AS posts, sum(engagement) AS engagement
                FROM published GROUP BY 1 ORDER BY 1
                """, p, (rs, i) -> group(DayOfWeek.of(rs.getInt("key")).name(), rs.getInt("posts"), rs.getInt("engagement")));
        List<TopPost> top = jdbc.query(PUBLISHED + """
                SELECT * FROM published ORDER BY engagement DESC, published_at DESC LIMIT 5
                """, p, (rs, i) -> new TopPost(rs.getLong("id"), rs.getString("title"),
                Platform.valueOf(rs.getString("platform")), rs.getString("category"),
                rs.getTimestamp("published_at").toInstant().toString(), rs.getString("external_url"),
                rs.getInt("likes"), rs.getInt("reposts"), rs.getInt("replies"), rs.getInt("quotes"),
                rs.getInt("engagement")));
        List<Day> days = days(p);
        Map<String, Object> punctuality = jdbc.queryForMap("""
                SELECT count(*) FILTER (WHERE scheduled_at IS NOT NULL) AS scheduled,
                       count(*) FILTER (WHERE status = 'PUBLISHED'
                                        AND published_at <= scheduled_at + interval '1 hour') AS on_time
                FROM posts
                WHERE owner_id = :owner AND scheduled_at >= :from AND scheduled_at < :to AND scheduled_at < now()
                """, p);
        return new Report(period, r[0], r[1].minusDays(1), partial, totals(p), totals(params(ownerId, zone, prev[0], prev[1])),
                byPlatform, byCategory, byWeekday, top, days, ((Number) punctuality.get("scheduled")).intValue(),
                ((Number) punctuality.get("on_time")).intValue());
    }

    @Transactional(readOnly = true)
    public Overview overview(Long ownerId, ZoneId zone) {
        LocalDate today = LocalDate.now(zone);
        MapSqlParameterSource last = params(ownerId, zone, today.minusDays(29), today.plusDays(1));
        MapSqlParameterSource before = params(ownerId, zone, today.minusDays(59), today.minusDays(29));
        Map<String, Object> counts = jdbc.queryForMap("""
                SELECT count(*) FILTER (WHERE status = 'IDEA') AS ideas,
                       count(*) FILTER (WHERE status = 'DRAFT') AS drafts,
                       count(*) FILTER (WHERE status = 'SCHEDULED' AND scheduled_at < now() + interval '7 days'
                                        AND scheduled_at >= now()) AS next7,
                       count(*) FILTER (WHERE status = 'FAILED') AS failed,
                       count(*) FILTER (WHERE status = 'SCHEDULED' AND platform <> 'BLUESKY'
                                        AND scheduled_at <= now()) AS due
                FROM posts WHERE owner_id = :owner
                """, last);
        return new Overview(num(counts, "ideas"), num(counts, "drafts"), num(counts, "next7"), num(counts, "failed"),
                num(counts, "due"), totals(last), totals(before), days(last));
    }

    private MapSqlParameterSource params(Long ownerId, ZoneId zone, LocalDate from, LocalDate to) {
        return new MapSqlParameterSource("owner", ownerId).addValue("zone", zone.getId())
                .addValue("from", Timestamp.from(from.atStartOfDay(zone).toInstant()))
                .addValue("to", Timestamp.from(to.atStartOfDay(zone).toInstant()))
                .addValue("fromDate", java.sql.Date.valueOf(from))
                .addValue("toDate", java.sql.Date.valueOf(to.minusDays(1)));
    }

    private Totals totals(MapSqlParameterSource p) {
        return jdbc.queryForObject(PUBLISHED + """
                SELECT count(*) AS posts, coalesce(sum(likes), 0) AS likes, coalesce(sum(reposts), 0) AS reposts,
                       coalesce(sum(replies), 0) AS replies, coalesce(sum(quotes), 0) AS quotes,
                       coalesce(sum(engagement), 0) AS engagement
                FROM published
                """, p, (rs, i) -> {
                    int posts = rs.getInt("posts");
                    int engagement = rs.getInt("engagement");
                    return new Totals(posts, rs.getInt("likes"), rs.getInt("reposts"), rs.getInt("replies"),
                            rs.getInt("quotes"), engagement, posts == 0 ? null : round((double) engagement / posts));
                });
    }

    private List<Group> groups(MapSqlParameterSource p, String expression) {
        return jdbc.query(PUBLISHED + "SELECT " + expression + " AS key, count(*) AS posts, sum(engagement) AS engagement "
                        + "FROM published GROUP BY 1 ORDER BY sum(engagement) DESC, 1",
                p, (rs, i) -> group(rs.getString("key"), rs.getInt("posts"), rs.getInt("engagement")));
    }

    /** One row per calendar day, including empty days (generate_series). */
    private List<Day> days(MapSqlParameterSource p) {
        return jdbc.query(PUBLISHED + """
                SELECT d::date AS day, count(pub.id) AS posts, coalesce(sum(pub.engagement), 0) AS engagement
                FROM generate_series(CAST(:fromDate AS date), CAST(:toDate AS date), interval '1 day') d
                LEFT JOIN published pub ON pub.day = d::date
                GROUP BY 1 ORDER BY 1
                """, p, (rs, i) -> new Day(rs.getDate("day").toLocalDate(), rs.getInt("posts"), rs.getInt("engagement")));
    }

    private static Group group(String key, int posts, int engagement) {
        return new Group(key, posts, engagement, posts == 0 ? null : round((double) engagement / posts));
    }

    private static int num(Map<String, Object> row, String key) {
        return ((Number) row.get(key)).intValue();
    }

    private static double round(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
