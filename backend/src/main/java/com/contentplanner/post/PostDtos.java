package com.contentplanner.post;

import com.contentplanner.media.MediaDtos.MediaResponse;
import com.contentplanner.post.PlatformRules.Issue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class PostDtos {

    private PostDtos() {
    }

    public record PostRequest(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 10000) String caption,
            @Size(max = 1000) String hashtags,
            @NotNull Platform platform,
            @Size(max = 60) String category,
            /* IDEA or DRAFT; scheduling goes through /schedule so it is validated. */
            PostStatus status,
            @Size(max = 20) List<Long> mediaIds,
            @Size(max = 5000) String notes) {
    }

    public record ScheduleRequest(@NotNull Instant scheduledAt) {
    }

    public record MarkPublishedRequest(
            @Size(max = 2048) @Pattern(regexp = "^$|^https?://.+", message = "must start with http:// or https://")
            String url,
            Instant publishedAt) {
    }

    public record MetricsRequest(@PositiveOrZero @Max(100_000_000) int likes, @PositiveOrZero @Max(100_000_000) int reposts,
            @PositiveOrZero @Max(100_000_000) int replies, @PositiveOrZero @Max(100_000_000) int quotes,
            @Min(0) Integer impressions) {
    }

    public record Metrics(int likes, int reposts, int replies, int quotes, Integer impressions, int engagement,
            Instant capturedAt, String source) {
    }

    public record PostResponse(Long id, String title, String caption, List<String> hashtags, Platform platform,
            String category, PostStatus status, Instant scheduledAt, Instant publishedAt, String externalUrl,
            String publishError, int attempts, String notes, List<MediaResponse> media, String composedText,
            int characters, Integer characterLimit, List<Issue> issues, boolean canSchedule, boolean dueForManualPosting,
            Metrics metrics, Instant createdAt, Instant updatedAt) {
    }
}
