package com.contentplanner.media;

import com.contentplanner.config.AppProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Short-lived signed URLs so <img> and <video> tags (which can't send a JWT) can load private media.
 * Expiry is rounded up to the hour so the same image gets the same URL and browsers can cache it.
 */
@Component
public class MediaUrlSigner {

    private final byte[] key;
    private final long ttlSeconds;
    private final Clock clock;

    @Autowired
    public MediaUrlSigner(AppProperties properties) {
        this(properties, Clock.systemUTC());
    }

    MediaUrlSigner(AppProperties properties, Clock clock) {
        this.key = ("media-url:" + properties.jwt().secret()).getBytes(StandardCharsets.UTF_8);
        this.ttlSeconds = properties.storage().urlTtlMinutes() * 60;
        this.clock = clock;
    }

    public String url(long mediaId) {
        long expires = ((clock.instant().getEpochSecond() + ttlSeconds) / 3600 + 1) * 3600;
        return "/api/public/media/" + mediaId + "?exp=" + expires + "&sig=" + sign(mediaId, expires);
    }

    public boolean verify(long mediaId, long expires, String signature) {
        if (signature == null || Instant.ofEpochSecond(expires).isBefore(clock.instant())) {
            return false;
        }
        return MessageDigest.isEqual(sign(mediaId, expires).getBytes(StandardCharsets.US_ASCII),
                signature.getBytes(StandardCharsets.US_ASCII));
    }

    private String sign(long mediaId, long expires) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            byte[] digest = mac.doFinal((mediaId + ":" + expires).getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
