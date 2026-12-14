package com.contentplanner.media;

import static org.assertj.core.api.Assertions.assertThat;

import com.contentplanner.config.AppProperties;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.web.util.UriComponentsBuilder;

class MediaUrlSignerTest {

    private static final AppProperties PROPS = new AppProperties(new AppProperties.Jwt("secret-for-tests-0123456789-abcdefghij", 60),
            null, null, null, null, null, null, new AppProperties.Storage("local", "x", null, null, null, 120));

    private static MediaUrlSigner at(String instant) {
        return new MediaUrlSigner(PROPS, Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
    }

    @Test
    void signedUrlVerifiesUntilItExpires() {
        String url = at("2030-01-01T10:15:00Z").url(42);
        var q = UriComponentsBuilder.fromUriString(url).build().getQueryParams();
        long exp = Long.parseLong(q.getFirst("exp"));
        String sig = q.getFirst("sig");

        assertThat(at("2030-01-01T11:00:00Z").verify(42, exp, sig)).isTrue();
        assertThat(at("2030-01-01T10:15:00Z").verify(43, exp, sig)).as("other file").isFalse();
        assertThat(at("2030-01-01T10:15:00Z").verify(42, exp + 3600, sig)).as("extended expiry").isFalse();
        assertThat(at("2030-01-02T10:15:00Z").verify(42, exp, sig)).as("expired").isFalse();
    }

    @Test
    void urlIsStableWithinTheHourSoBrowsersCanCache() {
        assertThat(at("2030-01-01T10:01:00Z").url(7)).isEqualTo(at("2030-01-01T10:59:00Z").url(7));
    }
}
