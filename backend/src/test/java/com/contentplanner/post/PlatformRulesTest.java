package com.contentplanner.post;

import static org.assertj.core.api.Assertions.assertThat;

import com.contentplanner.media.MediaKind;
import com.contentplanner.post.PlatformRules.Issue;
import com.contentplanner.post.PlatformRules.Level;
import com.contentplanner.post.PlatformRules.MediaInfo;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class PlatformRulesTest {

    private static final MediaInfo IMAGE = new MediaInfo(MediaKind.IMAGE, true);
    private static final MediaInfo VIDEO = new MediaInfo(MediaKind.VIDEO, true);

    private static List<String> errors(List<Issue> issues) {
        return issues.stream().filter(i -> i.level() == Level.ERROR).map(Issue::message).toList();
    }

    @Test
    void blueskyLimitsCharactersImagesAndVideo() {
        assertThat(errors(PlatformRules.check(Platform.BLUESKY, "x".repeat(300), List.of(), true))).isEmpty();
        assertThat(errors(PlatformRules.check(Platform.BLUESKY, "x".repeat(301), List.of(), true)))
                .containsExactly("Bluesky allows 300 characters; this post has 301");
        assertThat(errors(PlatformRules.check(Platform.BLUESKY, "hi", Collections.nCopies(5, IMAGE), true)))
                .contains("Bluesky allows up to 4 images per post");
        assertThat(errors(PlatformRules.check(Platform.BLUESKY, "hi", List.of(VIDEO), true))).hasSize(1);
    }

    @Test
    void blueskyWarnsAboutMissingAltTextAndConnection() {
        List<Issue> issues = PlatformRules.check(Platform.BLUESKY, "hi", List.of(new MediaInfo(MediaKind.IMAGE, false)), false);
        assertThat(PlatformRules.hasErrors(issues)).isFalse();
        assertThat(issues).extracting(Issue::level).containsOnly(Level.WARNING).hasSize(2);
    }

    @Test
    void instagramNeedsMediaAndAtMost30Hashtags() {
        assertThat(errors(PlatformRules.check(Platform.INSTAGRAM, "caption", List.of(), true)))
                .containsExactly("Instagram posts need at least one image or video");
        String tags = String.join(" ", Collections.nCopies(31, "#tag"));
        assertThat(errors(PlatformRules.check(Platform.INSTAGRAM, tags, List.of(IMAGE), true)))
                .containsExactly("Instagram allows at most 30 hashtags");
    }

    @Test
    void videoPlatformsNeedExactlyOneVideo() {
        assertThat(errors(PlatformRules.check(Platform.TIKTOK, "dance", List.of(IMAGE), true))).hasSize(1);
        assertThat(errors(PlatformRules.check(Platform.YOUTUBE, "vlog", List.of(VIDEO), true))).isEmpty();
    }

    @Test
    void emptyPostsAreRejectedEverywhere() {
        assertThat(errors(PlatformRules.check(Platform.OTHER, " ", List.of(), true))).containsExactly("Add a caption or media");
    }
}
