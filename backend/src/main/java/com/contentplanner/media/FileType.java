package com.contentplanner.media;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;

/**
 * Detects the real file type from its first bytes ("magic numbers") instead of trusting the
 * file name or the browser's Content-Type, so a renamed executable can't pass as an image.
 */
public enum FileType {
    JPEG("image/jpeg", "jpg", MediaKind.IMAGE),
    PNG("image/png", "png", MediaKind.IMAGE),
    GIF("image/gif", "gif", MediaKind.IMAGE),
    WEBP("image/webp", "webp", MediaKind.IMAGE),
    MP4("video/mp4", "mp4", MediaKind.VIDEO),
    MOV("video/quicktime", "mov", MediaKind.VIDEO);

    public final String contentType;
    public final String extension;
    public final MediaKind kind;

    FileType(String contentType, String extension, MediaKind kind) {
        this.contentType = contentType;
        this.extension = extension;
        this.kind = kind;
    }

    public static Optional<FileType> detect(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return Optional.of(JPEG);
        }
        if (b.length >= 8 && Arrays.equals(Arrays.copyOf(b, 8),
                new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A})) {
            return Optional.of(PNG);
        }
        if (startsWith(b, 0, "GIF87a") || startsWith(b, 0, "GIF89a")) {
            return Optional.of(GIF);
        }
        if (startsWith(b, 0, "RIFF") && startsWith(b, 8, "WEBP")) {
            return Optional.of(WEBP);
        }
        if (startsWith(b, 4, "ftyp")) {
            return Optional.of(startsWith(b, 8, "qt  ") ? MOV : MP4);
        }
        return Optional.empty();
    }

    private static boolean startsWith(byte[] b, int offset, String ascii) {
        byte[] expected = ascii.getBytes(StandardCharsets.US_ASCII);
        if (b.length < offset + expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if (b[offset + i] != expected[i]) {
                return false;
            }
        }
        return true;
    }
}
