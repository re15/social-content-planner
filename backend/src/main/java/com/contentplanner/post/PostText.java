package com.contentplanner.post;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Text helpers shared by validation, previews and publishing. */
public final class PostText {

    private static final Pattern GRAPHEME = Pattern.compile("\\X");

    private PostText() {
    }

    /** "#Java, spring-boot  #java" → "Java spring-boot" (de-duplicated case-insensitively, order kept). */
    public static String normaliseHashtags(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        Set<String> seen = new LinkedHashSet<>();
        List<String> out = new ArrayList<>();
        for (String part : raw.split("[\\s,;]+")) {
            String tag = part.replaceAll("^#+", "").replaceAll("[^\\p{L}\\p{N}_\\-]", "");
            if (!tag.isEmpty() && tag.length() <= 64 && seen.add(tag.toLowerCase(Locale.ROOT))) {
                out.add(tag);
            }
        }
        return String.join(" ", out);
    }

    /** The text that is actually posted: caption, a blank line, then hashtags not already in the caption. */
    public static String compose(String caption, List<String> hashtags) {
        String text = caption == null ? "" : caption.strip();
        String lower = text.toLowerCase(Locale.ROOT);
        List<String> extra = hashtags.stream()
                .filter(t -> !Pattern.compile("(^|\\s)#" + Pattern.quote(t.toLowerCase(Locale.ROOT)) + "\\b")
                        .matcher(lower).find())
                .map(t -> "#" + t).toList();
        if (extra.isEmpty()) {
            return text;
        }
        return text.isEmpty() ? String.join(" ", extra) : text + "\n\n" + String.join(" ", extra);
    }

    /** User-perceived characters (extended grapheme clusters): an emoji with modifiers counts as one. */
    public static int graphemes(String text) {
        Matcher m = GRAPHEME.matcher(text);
        int count = 0;
        while (m.find()) {
            count++;
        }
        return count;
    }

    public static int hashtagCount(String text) {
        Matcher m = Pattern.compile("(^|\\s)#[\\p{L}\\p{N}_]+").matcher(text);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n;
    }
}
