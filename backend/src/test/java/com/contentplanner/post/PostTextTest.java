package com.contentplanner.post;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class PostTextTest {

    @Test
    void normalisesHashtagInput() {
        assertThat(PostText.normaliseHashtags("#Plants, plants  #house-plants;#a!b ##java")).isEqualTo("Plants house-plants ab java");
        assertThat(PostText.normaliseHashtags("  ")).isEmpty();
    }

    @Test
    void composeAppendsOnlyTagsNotAlreadyInTheCaption() {
        assertThat(PostText.compose("Water less. #plantcare", List.of("PlantCare", "monstera")))
                .isEqualTo("Water less. #plantcare\n\n#monstera");
        assertThat(PostText.compose("", List.of("a", "b"))).isEqualTo("#a #b");
        assertThat(PostText.compose("Just text", List.of())).isEqualTo("Just text");
    }

    @Test
    void countsWhatPeopleSeeAsOneCharacter() {
        assertThat(PostText.graphemes("abc")).isEqualTo(3);
        assertThat(PostText.graphemes("👩‍👩‍👧")).as("family emoji with joiners").isEqualTo(1);
        assertThat(PostText.graphemes("🇩🇪")).as("flag").isEqualTo(1);
        assertThat(PostText.graphemes("é")).as("e + combining accent").isEqualTo(1);
    }
}
