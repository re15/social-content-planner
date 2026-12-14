package com.contentplanner.bluesky;

import static org.assertj.core.api.Assertions.assertThat;

import com.contentplanner.bluesky.RichText.Facet;
import com.contentplanner.bluesky.RichText.Kind;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RichTextTest {

    private static List<Facet> facets(String text) {
        return RichText.facets(text, h -> h.equals("alice.bsky.social") ? Optional.of("did:plc:alice") : Optional.empty());
    }

    /** The bytes a facet points at, decoded: what Bluesky will highlight. */
    private static String covered(String text, Facet f) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        return new String(Arrays.copyOfRange(bytes, f.byteStart(), f.byteEnd()), StandardCharsets.UTF_8);
    }

    @Test
    void offsetsAreUtf8BytesEvenAfterEmoji() {
        String text = "🌿🪴 New guide: https://example.com/care #plantcare";
        List<Facet> facets = facets(text);
        assertThat(facets).extracting(Facet::kind).containsExactly(Kind.LINK, Kind.TAG);
        assertThat(covered(text, facets.get(0))).isEqualTo("https://example.com/care");
        assertThat(covered(text, facets.get(1))).isEqualTo("#plantcare");
        assertThat(facets.get(0).byteStart()).as("each emoji is 4 bytes but 2 Java chars").isEqualTo(20);
    }

    @Test
    void trailingPunctuationIsNotPartOfALink() {
        String text = "Read this (https://example.com/a?b=1).";
        assertThat(covered(text, facets(text).get(0))).isEqualTo("https://example.com/a?b=1");
    }

    @Test
    void hashtagsInsideUrlsAndNumericTagsAreIgnored() {
        String text = "See https://example.com/#section and #2024 but #summer2024";
        assertThat(facets(text)).extracting(Facet::kind, Facet::value)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(Kind.LINK, "https://example.com/#section"),
                        org.assertj.core.groups.Tuple.tuple(Kind.TAG, "summer2024"));
    }

    @Test
    void mentionsBecomeDidsWhenTheHandleExists() {
        String text = "Thanks @alice.bsky.social and @nobody.example!";
        List<Facet> facets = facets(text);
        assertThat(facets).hasSize(1);
        assertThat(facets.get(0).value()).isEqualTo("did:plc:alice");
        assertThat(covered(text, facets.get(0))).isEqualTo("@alice.bsky.social");
    }

    @Test
    void recordShapeMatchesTheLexicon() {
        var record = RichText.toRecord(facets("#tag"));
        assertThat(record).hasSize(1);
        assertThat(record.get(0)).containsEntry("index", java.util.Map.of("byteStart", 0, "byteEnd", 4));
        assertThat(record.get(0).get("features").toString()).contains("app.bsky.richtext.facet#tag", "tag=tag");
    }
}
