package com.contentplanner.bluesky;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Random;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ImagePrepTest {

    private static byte[] png(int w, int h, boolean noisy) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Random r = new Random(1);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                img.setRGB(x, y, noisy ? r.nextInt() | 0xFF000000 : 0xFF2E8B57);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    @Test
    void smallImagesAreKeptAsTheyAre() throws Exception {
        byte[] small = png(400, 300, false);
        ImagePrep.Prepared prepared = ImagePrep.forBluesky(small, "image/png");
        assertThat(prepared.bytes()).isSameAs(small);
        assertThat(prepared.width()).isEqualTo(400);
    }

    @Test
    void largeImagesAreScaledAndRecompressedUnderTheLimit() throws Exception {
        byte[] big = png(2600, 1950, true); // random noise compresses badly: several MB
        assertThat(big.length).isGreaterThan(ImagePrep.MAX_BYTES);
        ImagePrep.Prepared prepared = ImagePrep.forBluesky(big, "image/png");
        assertThat(prepared.bytes().length).isLessThanOrEqualTo(ImagePrep.MAX_BYTES);
        assertThat(prepared.contentType()).isEqualTo("image/jpeg");
        BufferedImage out = ImageIO.read(new ByteArrayInputStream(prepared.bytes()));
        assertThat(Math.max(out.getWidth(), out.getHeight())).isLessThanOrEqualTo(ImagePrep.MAX_SIDE);
        assertThat((double) out.getWidth() / out.getHeight()).as("aspect ratio kept").isCloseTo(4.0 / 3, org.assertj.core.data.Offset.offset(0.01));
    }
}
