package com.contentplanner.post;

public enum PostStatus {
    IDEA,
    DRAFT,
    SCHEDULED,
    /** Claimed by the publisher; never shown for long. */
    PUBLISHING,
    PUBLISHED,
    FAILED
}
