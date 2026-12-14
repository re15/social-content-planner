package com.contentplanner.media;

import jakarta.validation.constraints.Size;
import java.time.Instant;

public final class MediaDtos {

    private MediaDtos() {
    }

    public record MediaResponse(Long id, String fileName, String contentType, MediaKind kind, long sizeBytes,
            Integer width, Integer height, String altText, String url, long usedIn, Instant createdAt) {
    }

    public record AltTextRequest(@Size(max = 1000) String altText) {
    }
}
