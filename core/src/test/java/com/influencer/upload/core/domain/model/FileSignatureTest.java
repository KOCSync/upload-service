package com.influencer.upload.core.domain.model;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class FileSignatureTest {

    private static byte[] b(int... v) {
        byte[] out = new byte[v.length];
        for (int i = 0; i < v.length; i++) {
            out[i] = (byte) v[i];
        }
        return out;
    }

    @Test
    void detectsWhitelistedTypes() {
        assertThat(FileSignature.detect(b(0xFF, 0xD8, 0xFF, 0xDB))).contains("jpg");
        assertThat(FileSignature.detect(b(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A))).contains("png");
        assertThat(FileSignature.detect("%PDF-1.4".getBytes(StandardCharsets.US_ASCII))).contains("pdf");
        assertThat(FileSignature.detect(b(0, 0, 0, 0x20, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm', 0, 0, 2, 0)))
                .contains("mp4");
    }

    @Test
    void unknownTruncatedOrEmptyIsNotDetected() {
        assertThat(FileSignature.detect(null)).isEmpty();
        assertThat(FileSignature.detect(new byte[0])).isEmpty();
        assertThat(FileSignature.detect(b(0xFF, 0xD8))).isEmpty();                       // jpg cụt
        assertThat(FileSignature.detect(b(0x89, 'P', 'N', 'G'))).isEmpty();               // png cụt
        assertThat(FileSignature.detect("GIF89a".getBytes(StandardCharsets.US_ASCII))).isEmpty();
        assertThat(FileSignature.detect(" %PDF-1.4".getBytes(StandardCharsets.US_ASCII))).isEmpty();
        // HEIC / 3gp / QuickTime có hộp ftyp nhưng không phải mp4
        assertThat(FileSignature.detect(b(0, 0, 0, 0x18, 'f', 't', 'y', 'p', 'h', 'e', 'i', 'c', 0, 0, 0, 0,
                'm', 'i', 'f', '1', 'h', 'e', 'i', 'c'))).isEmpty();
        assertThat(FileSignature.detect(b(0, 0, 0, 0x14, 'f', 't', 'y', 'p', '3', 'g', 'p', '4', 0, 0, 0, 0,
                '3', 'g', 'p', '4'))).isEmpty();
        assertThat(FileSignature.detect(b(0, 0, 0, 0x08, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm'))).isEmpty(); // size sai
    }

    @Test
    void compatibleBrandOnlyCountsInsideFtypBox() {
        // hộp ftyp dài 16 byte (không có compatible brand); "isom" nằm sau hộp thì không tính
        assertThat(FileSignature.detect(b(0, 0, 0, 0x10, 'f', 't', 'y', 'p', 'x', 'x', 'x', 'x', 0, 0, 0, 0,
                'i', 's', 'o', 'm'))).isEmpty();
        assertThat(FileSignature.detect(b(0, 0, 0, 0x14, 'f', 't', 'y', 'p', 'x', 'x', 'x', 'x', 0, 0, 0, 0,
                'i', 's', 'o', 'm'))).contains("mp4");
    }

    @Test
    void contentTypeMatching() {
        assertThat(FileSignature.contentTypeMatches(null, "png")).isTrue();
        assertThat(FileSignature.contentTypeMatches("application/octet-stream", "png")).isTrue();
        assertThat(FileSignature.contentTypeMatches("IMAGE/PNG; charset=binary", "png")).isTrue();
        assertThat(FileSignature.contentTypeMatches("image/jpg", "jpg")).isTrue();
        assertThat(FileSignature.contentTypeMatches("image/x-png", "png")).isTrue();
        assertThat(FileSignature.contentTypeMatches("image/jfif", "jpg")).isTrue();
        assertThat(FileSignature.contentTypeMatches("image/jpeg", "png")).isFalse();
        assertThat(FileSignature.contentTypeMatches("video/quicktime", "mp4")).isFalse();
        assertThat(FileSignature.normalize("JPEG")).isEqualTo("jpg");
    }
}
