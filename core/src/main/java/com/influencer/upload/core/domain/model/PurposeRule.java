package com.influencer.upload.core.domain.model;

import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Quy tắc của một loại file. Khai ở server (application.yml), client chỉ gửi tên purpose.
 *
 * @param purpose          vd CONTENT_DRAFT, BUSINESS_CERTIFICATE
 * @param role             role JWT được upload (koc, business)
 * @param formats          đuôi file / format Cloudinary cho phép, chữ thường (vd mp4; jpg, png, pdf)
 * @param maxBytes         dung lượng tối đa một file (không vượt giới hạn gói Cloudinary)
 * @param resourceType     image / video / raw (Cloudinary coi PDF là image)
 * @param folder           thư mục con trên Cloudinary (sau tiền tố môi trường)
 * @param requiresCampaign bắt buộc gửi campaignId (gắn ngữ cảnh, chống nộp chéo campaign)
 * @param dailyBytes       tổng dung lượng khai báo mỗi người / 24 giờ cho purpose này
 */
public record PurposeRule(String purpose,
                          String role,
                          Set<String> formats,
                          long maxBytes,
                          String resourceType,
                          String folder,
                          boolean requiresCampaign,
                          long dailyBytes) {

    private static final Set<String> RESOURCE_TYPES = Set.of("image", "video", "raw");

    public PurposeRule {
        Objects.requireNonNull(purpose, "purpose");
        Objects.requireNonNull(role, "role");
        formats = Set.copyOf(formats.stream().map(f -> f.trim().toLowerCase(Locale.ROOT)).toList());
        if (formats.isEmpty()) {
            throw new IllegalArgumentException(purpose + ": formats trống");
        }
        if (maxBytes <= 0 || dailyBytes < maxBytes) {
            throw new IllegalArgumentException(purpose + ": cần maxBytes > 0 và dailyBytes >= maxBytes");
        }
        if (!RESOURCE_TYPES.contains(resourceType)) {
            throw new IllegalArgumentException(purpose + ": resourceType phải là image / video / raw");
        }
        if (folder == null || !folder.matches("^[a-z0-9-]+(/[a-z0-9-]+)*$")) {
            throw new IllegalArgumentException(purpose + ": folder chỉ gồm a-z, 0-9, '-', '/'");
        }
    }

    /** Đuôi file (chữ thường, không dấu chấm) hoặc chuỗi rỗng. jpeg quy về jpg như Cloudinary. */
    public static String extensionOf(String filename) {
        if (filename == null) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        String ext = dot < 0 ? "" : filename.substring(dot + 1).trim().toLowerCase(Locale.ROOT);
        return "jpeg".equals(ext) ? "jpg" : ext;
    }

    public boolean allows(String format) {
        return format != null && formats.contains("jpeg".equals(format) ? "jpg" : format.toLowerCase(Locale.ROOT));
    }
}
