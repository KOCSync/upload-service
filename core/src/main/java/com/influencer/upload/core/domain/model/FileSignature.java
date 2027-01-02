package com.influencer.upload.core.domain.model;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Nhận diện loại file thật từ chữ ký đầu file (magic bytes), chỉ cần vài trăm byte đầu.
 * Chỉ nhận các loại nằm trong whitelist purpose hiện có: jpg, png, pdf, mp4.
 */
public final class FileSignature {

    /** Số byte đầu file cần đọc để nhận diện (đủ cho hộp ftyp của mp4). */
    public static final int HEAD_BYTES = 512;

    private static final byte[] JPG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] PDF = {'%', 'P', 'D', 'F', '-'};

    /** Brand ISO BMFF của mp4 (không gồm QuickTime "qt  ", 3gp, HEIF/AVIF, m4a). */
    private static final Set<String> MP4_BRANDS = Set.of(
            "isom", "iso2", "iso3", "iso4", "iso5", "iso6", "iso7", "iso8", "iso9",
            "mp41", "mp42", "mp71", "avc1", "M4V ", "M4VH", "M4VP", "dash", "MSNV", "NDAS", "XAVC", "mmp4", "f4v ");

    /** Content-Type khai báo → loại file. application/octet-stream coi như không khai. */
    private static final Map<String, String> CONTENT_TYPES = Map.ofEntries(
            Map.entry("image/jpeg", "jpg"),
            Map.entry("image/jpg", "jpg"),
            Map.entry("image/pjpeg", "jpg"),
            Map.entry("image/jfif", "jpg"),
            Map.entry("image/png", "png"),
            Map.entry("image/x-png", "png"),
            Map.entry("application/pdf", "pdf"),
            Map.entry("application/x-pdf", "pdf"),
            Map.entry("video/mp4", "mp4"));

    private FileSignature() {
    }

    /** Loại file thật (jpg, png, pdf, mp4) hoặc rỗng nếu không nhận ra. */
    public static Optional<String> detect(byte[] head) {
        if (head == null || head.length == 0) {
            return Optional.empty();
        }
        if (startsWith(head, JPG)) {
            return Optional.of("jpg");
        }
        if (startsWith(head, PNG)) {
            return Optional.of("png");
        }
        if (startsWith(head, PDF)) {
            return Optional.of("pdf");
        }
        if (isMp4(head)) {
            return Optional.of("mp4");
        }
        return Optional.empty();
    }

    /**
     * Content-Type khai báo có khớp loại file không. Không khai (null) hoặc application/octet-stream thì bỏ qua;
     * khai một loại lạ (vd image/gif) cho file png là không khớp.
     */
    public static boolean contentTypeMatches(String contentType, String format) {
        if (contentType == null) {
            return true;
        }
        String ct = contentType.trim().toLowerCase(Locale.ROOT);
        int semi = ct.indexOf(';');
        if (semi >= 0) {
            ct = ct.substring(0, semi).trim();
        }
        if (ct.isEmpty() || "application/octet-stream".equals(ct)) {
            return true;
        }
        return format.equals(CONTENT_TYPES.get(ct));
    }

    /** jpeg → jpg, chữ thường. */
    public static String normalize(String format) {
        if (format == null) {
            return null;
        }
        String f = format.trim().toLowerCase(Locale.ROOT);
        return "jpeg".equals(f) ? "jpg" : f;
    }

    /** Hộp đầu tiên là ftyp (size 4 byte + "ftyp"), major brand hoặc một compatible brand thuộc mp4. */
    private static boolean isMp4(byte[] head) {
        if (head.length < 12 || !"ftyp".equals(ascii(head, 4))) {
            return false;
        }
        long boxSize = ((head[0] & 0xFFL) << 24) | ((head[1] & 0xFFL) << 16) | ((head[2] & 0xFFL) << 8) | (head[3] & 0xFFL);
        if (boxSize < 16 && boxSize != 0 && boxSize != 1) {
            return false;
        }
        if (MP4_BRANDS.contains(ascii(head, 8))) {
            return true;
        }
        // bỏ qua minor_version (byte 12-15), compatible brands từ byte 16 tới hết hộp (trong phần đã đọc)
        int end = (int) Math.min(head.length, boxSize < 16 ? head.length : boxSize);
        for (int i = 16; i + 4 <= end; i += 4) {
            if (MP4_BRANDS.contains(ascii(head, i))) {
                return true;
            }
        }
        return false;
    }

    private static boolean startsWith(byte[] head, byte[] prefix) {
        return head.length >= prefix.length && Arrays.equals(head, 0, prefix.length, prefix, 0, prefix.length);
    }

    private static String ascii(byte[] head, int offset) {
        return new String(head, offset, 4, StandardCharsets.ISO_8859_1);
    }
}
