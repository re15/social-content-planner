package com.contentplanner.bluesky;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds Bluesky "facets": the links, hashtags and @mentions inside a post's text. The AT Protocol
 * addresses them by <b>UTF-8 byte</b> offsets, not Java (UTF-16) character indexes, so an emoji
 * before a link would otherwise shift every facet after it.
 */
public final class RichText {

    private static final Pattern URL = Pattern.compile("https?://[^\\s<>\"]+[^\\s<>\".,;:!?)\\]'’]");
    private static final Pattern TAG = Pattern.compile("(?<=^|\\s)#([\\p{L}\\p{N}_]*[\\p{L}_][\\p{L}\\p{N}_]*)");
    private static final Pattern MENTION = Pattern.compile("(?<=^|\\s|\\()@([a-zA-Z0-9][a-zA-Z0-9.-]*\\.[a-zA-Z]{2,})");

    public enum Kind { LINK, TAG, MENTION }

    /** value: the URL, the tag without '#', or the mentioned account's DID. */
    public record Facet(int byteStart, int byteEnd, Kind kind, String value) {
    }

    private RichText() {
    }

    /** @param resolveHandle handle → DID; mentions that can't be resolved stay plain text */
    public static List<Facet> facets(String text, Function<String, Optional<String>> resolveHandle) {
        List<Facet> out = new ArrayList<>();
        List<int[]> urlSpans = new ArrayList<>();
        Matcher url = URL.matcher(text);
        while (url.find()) {
            urlSpans.add(new int[] {url.start(), url.end()});
            out.add(new Facet(bytes(text, url.start()), bytes(text, url.end()), Kind.LINK, url.group()));
        }
        Matcher tag = TAG.matcher(text);
        while (tag.find()) {
            if (insideAny(urlSpans, tag.start()) || tag.group(1).length() > 64) {
                continue;
            }
            out.add(new Facet(bytes(text, tag.start()), bytes(text, tag.end()), Kind.TAG, tag.group(1)));
        }
        Matcher mention = MENTION.matcher(text);
        Map<String, Optional<String>> cache = new LinkedHashMap<>();
        while (mention.find()) {
            if (insideAny(urlSpans, mention.start())) {
                continue;
            }
            String handle = mention.group(1).toLowerCase(java.util.Locale.ROOT);
            Optional<String> did = cache.computeIfAbsent(handle, resolveHandle);
            did.ifPresent(d -> out.add(new Facet(bytes(text, mention.start()), bytes(text, mention.end()),
                    Kind.MENTION, d)));
        }
        out.sort((a, b) -> Integer.compare(a.byteStart(), b.byteStart()));
        return out;
    }

    /** Converts a facet list into the record JSON shape (app.bsky.richtext.facet). */
    public static List<Map<String, Object>> toRecord(List<Facet> facets) {
        return facets.stream().map(f -> {
            Map<String, Object> feature = switch (f.kind()) {
                case LINK -> Map.of("$type", "app.bsky.richtext.facet#link", "uri", f.value());
                case TAG -> Map.of("$type", "app.bsky.richtext.facet#tag", "tag", f.value());
                case MENTION -> Map.of("$type", "app.bsky.richtext.facet#mention", "did", f.value());
            };
            return Map.<String, Object>of(
                    "index", Map.of("byteStart", f.byteStart(), "byteEnd", f.byteEnd()),
                    "features", List.of(feature));
        }).toList();
    }

    static int bytes(String text, int charIndex) {
        return text.substring(0, charIndex).getBytes(StandardCharsets.UTF_8).length;
    }

    private static boolean insideAny(List<int[]> spans, int index) {
        return spans.stream().anyMatch(s -> index >= s[0] && index < s[1]);
    }
}
