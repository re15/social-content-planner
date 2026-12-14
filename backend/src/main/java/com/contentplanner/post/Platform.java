package com.contentplanner.post;

/** Where a post goes. Only Bluesky is published automatically; the others get a "time to post" reminder. */
public enum Platform {
    BLUESKY("Bluesky", true),
    INSTAGRAM("Instagram", false),
    LINKEDIN("LinkedIn", false),
    TIKTOK("TikTok", false),
    YOUTUBE("YouTube", false),
    OTHER("Other", false);

    public final String label;
    public final boolean autoPublish;

    Platform(String label, boolean autoPublish) {
        this.label = label;
        this.autoPublish = autoPublish;
    }
}
