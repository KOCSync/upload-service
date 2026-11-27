package com.influencer.upload.infra.cloudinary;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Cloudinary console → Settings → API Keys. Thiếu 1 trong 3 key → service vẫn chạy, API upload trả 503.
 *
 * @param apiBaseUrl https://api.cloudinary.com (test trỏ sang server giả)
 */
@ConfigurationProperties(prefix = "app.cloudinary")
public record CloudinaryProperties(String cloudName, String apiKey, String apiSecret, String apiBaseUrl) {

    public CloudinaryProperties {
        cloudName = trim(cloudName);
        apiKey = trim(apiKey);
        apiSecret = trim(apiSecret);
        apiBaseUrl = apiBaseUrl == null || apiBaseUrl.isBlank() ? "https://api.cloudinary.com"
                : apiBaseUrl.replaceAll("/+$", "");
        if (!cloudName.isEmpty() && !cloudName.matches("^[A-Za-z0-9_-]{1,100}$")) {
            throw new IllegalStateException("CLOUDINARY_CLOUD_NAME không hợp lệ");
        }
    }

    public boolean configured() {
        return !cloudName.isEmpty() && !apiKey.isEmpty() && !apiSecret.isEmpty();
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
