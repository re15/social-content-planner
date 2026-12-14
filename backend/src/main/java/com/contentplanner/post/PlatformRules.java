package com.contentplanner.post;

import com.contentplanner.media.MediaKind;
import java.util.ArrayList;
import java.util.List;

/**
 * Per-platform publishing limits, checked while editing and again before scheduling. Errors block
 * scheduling; warnings are advice. A pure function, so the rules are easy to test and to extend.
 */
public final class PlatformRules {

    public enum Level { ERROR, WARNING }

    public record Issue(Level level, String message) {
    }

    public record MediaInfo(MediaKind kind, boolean hasAltText) {
    }

    private PlatformRules() {
    }

    public static List<Issue> check(Platform platform, String text, List<MediaInfo> media, boolean blueskyConnected) {
        List<Issue> issues = new ArrayList<>();
        int length = PostText.graphemes(text);
        long images = media.stream().filter(m -> m.kind() == MediaKind.IMAGE).count();
        long videos = media.stream().filter(m -> m.kind() == MediaKind.VIDEO).count();

        if (text.isBlank() && media.isEmpty()) {
            issues.add(new Issue(Level.ERROR, "Add a caption or media"));
        }
        switch (platform) {
            case BLUESKY -> {
                limit(issues, length, 300, "Bluesky");
                if (videos > 0) {
                    issues.add(new Issue(Level.ERROR, "Videos can't be published to Bluesky from here; use images"));
                }
                if (images > 4) {
                    issues.add(new Issue(Level.ERROR, "Bluesky allows up to 4 images per post"));
                }
                if (media.stream().anyMatch(m -> m.kind() == MediaKind.IMAGE && !m.hasAltText())) {
                    issues.add(new Issue(Level.WARNING, "Add alt text so people using screen readers can follow"));
                }
                if (!blueskyConnected) {
                    issues.add(new Issue(Level.WARNING, "Connect Bluesky in Settings to publish automatically"));
                }
            }
            case INSTAGRAM -> {
                limit(issues, length, 2200, "Instagram");
                if (media.isEmpty()) {
                    issues.add(new Issue(Level.ERROR, "Instagram posts need at least one image or video"));
                }
                if (media.size() > 10) {
                    issues.add(new Issue(Level.ERROR, "Instagram carousels have at most 10 items"));
                }
                if (PostText.hashtagCount(text) > 30) {
                    issues.add(new Issue(Level.ERROR, "Instagram allows at most 30 hashtags"));
                }
            }
            case LINKEDIN -> {
                limit(issues, length, 3000, "LinkedIn");
                if (videos > 0 && images > 0) {
                    issues.add(new Issue(Level.ERROR, "LinkedIn posts can have images or one video, not both"));
                }
                if (images > 9) {
                    issues.add(new Issue(Level.ERROR, "LinkedIn allows up to 9 images per post"));
                }
            }
            case TIKTOK -> {
                limit(issues, length, 2200, "TikTok");
                if (videos != 1) {
                    issues.add(new Issue(Level.ERROR, "TikTok posts need exactly one video"));
                }
            }
            case YOUTUBE -> {
                limit(issues, length, 5000, "YouTube descriptions");
                if (videos != 1) {
                    issues.add(new Issue(Level.ERROR, "YouTube uploads need exactly one video"));
                }
            }
            case OTHER -> { }
        }
        return issues;
    }

    private static void limit(List<Issue> issues, int length, int max, String name) {
        if (length > max) {
            issues.add(new Issue(Level.ERROR, name + " allows " + max + " characters; this post has " + length));
        }
    }

    public static boolean hasErrors(List<Issue> issues) {
        return issues.stream().anyMatch(i -> i.level() == Level.ERROR);
    }
}
