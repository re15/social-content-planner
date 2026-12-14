package com.contentplanner.report;

import com.contentplanner.post.Platform;
import java.time.LocalDate;
import java.util.List;

public final class ReportDtos {

    private ReportDtos() {
    }

    public enum Period { WEEK, MONTH }

    public record Totals(int posts, int likes, int reposts, int replies, int quotes, int engagement,
            Double engagementPerPost) {
    }

    public record Group(String key, int posts, int engagement, Double engagementPerPost) {
    }

    public record TopPost(Long id, String title, Platform platform, String category, String publishedAt,
            String externalUrl, int likes, int reposts, int replies, int quotes, int engagement) {
    }

    public record Day(LocalDate date, int posts, int engagement) {
    }

    /**
     * Posts are counted in the period they were published; engagement is their latest known total.
     * When {@code inProgress}, {@code previous} covers only as many days of the previous period as have passed.
     */
    public record Report(Period period, LocalDate start, LocalDate end, boolean inProgress, Totals totals, Totals previous,
            List<Group> byPlatform, List<Group> byCategory, List<Group> byWeekday, List<TopPost> top,
            List<Day> days, int scheduledInPeriod, int publishedOnTime) {
    }

    public record Overview(int ideas, int drafts, int scheduledNext7Days, int failed, int dueForManualPosting,
            Totals last30Days, Totals previous30Days, List<Day> last30) {
    }
}
