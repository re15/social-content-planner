package com.contentplanner.media;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class FileTypeTest {

    private static byte[] bytes(int... values) {
        byte[] b = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            b[i] = (byte) values[i];
        }
        return b;
    }

    @Test
    void detectsByContentNotByName() {
        assertThat(FileType.detect(bytes(0xFF, 0xD8, 0xFF, 0xE0))).contains(FileType.JPEG);
        assertThat(FileType.detect(bytes(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0))).contains(FileType.PNG);
        assertThat(FileType.detect("GIF89a....".getBytes(StandardCharsets.US_ASCII))).contains(FileType.GIF);
        assertThat(FileType.detect("RIFF\0\0\0\0WEBPVP8 ".getBytes(StandardCharsets.US_ASCII))).contains(FileType.WEBP);
        assertThat(FileType.detect("\0\0\0\u0018ftypisom".getBytes(StandardCharsets.US_ASCII))).contains(FileType.MP4);
        assertThat(FileType.detect("\0\0\0\u0014ftypqt  ".getBytes(StandardCharsets.US_ASCII))).contains(FileType.MOV);
    }

    @Test
    void rejectsEverythingElse() {
        assertThat(FileType.detect("MZ\u0090\0 executable".getBytes(StandardCharsets.ISO_8859_1))).isEmpty();
        assertThat(FileType.detect("<svg onload=alert(1)>".getBytes(StandardCharsets.US_ASCII))).isEmpty();
        assertThat(FileType.detect(new byte[0])).isEmpty();
    }

    @Test
    void cleansFileNames() {
        assertThat(MediaService.cleanName("../../etc/passwd", FileType.PNG)).isEqualTo("passwd");
        assertThat(MediaService.cleanName("C:\\photos\\my <plant>.png", FileType.PNG)).isEqualTo("my _plant_.png");
        assertThat(MediaService.cleanName("", FileType.JPEG)).isEqualTo("upload");
    }
}
