package com.influencer.upload.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/** app.upload.* trong application.yml (mỗi giá trị có biến môi trường UPLOAD_* tương ứng). */
@ConfigurationProperties(prefix = "app.upload")
public record UploadProperties(String folderPrefix,
                               Duration pendingTtl,
                               Duration readyTtl,
                               int perMinute,
                               int perDay,
                               int maxUnattached,
                               int rejectLockout,
                               double usageWarnPercent,
                               double usageBlockPercent,
                               Duration maxUrlTtl,
                               int cleanupBatch,
                               Map<String, Purpose> purposes) {

    /**
     * @param maxBytes   không vượt giới hạn gói Cloudinary (Free: video 100 MB, image / raw 10 MB)
     * @param dailyBytes tổng dung lượng / người / 24 giờ
     */
    public record Purpose(String role, List<String> formats, DataSize maxBytes, String resourceType, String folder,
                          boolean requiresCampaign, DataSize dailyBytes) {
    }
}
