package com.influencer.upload.core.application.service;

import java.time.Duration;

/**
 * Giới hạn chung (application.yml → app.upload.*).
 *
 * @param folderPrefix      tiền tố thư mục Cloudinary theo môi trường, vd ko-sync/dev
 * @param pendingTtl        hạn gọi complete sau khi xin chữ ký (chữ ký Cloudinary sống 1 giờ)
 * @param readyTtl          file READY chưa gắn quá hạn này thì bị dọn
 * @param perMinute         số lần xin chữ ký / người / phút
 * @param perDay            số lần xin chữ ký / người / 24 giờ
 * @param maxUnattached     số file PENDING + READY tối đa / người (trên mọi campaign)
 * @param rejectLockout     bị REJECTED từng này lần trong 24 giờ thì khoá xin chữ ký
 * @param usageWarnPercent  mức dùng gói Cloudinary bắt đầu cảnh báo
 * @param usageBlockPercent mức dùng gói Cloudinary ngừng cấp chữ ký
 * @param maxUrlTtl         hạn tối đa của link tải
 * @param cleanupBatch      số bản ghi mỗi loại xử lý mỗi lượt dọn
 */
public record UploadLimits(String folderPrefix,
                           Duration pendingTtl,
                           Duration readyTtl,
                           int perMinute,
                           int perDay,
                           int maxUnattached,
                           int rejectLockout,
                           double usageWarnPercent,
                           double usageBlockPercent,
                           Duration maxUrlTtl,
                           int cleanupBatch) {

    public UploadLimits {
        if (folderPrefix == null || !folderPrefix.matches("^[a-z0-9-]+(/[a-z0-9-]+)*$")) {
            throw new IllegalArgumentException("UPLOAD_FOLDER_PREFIX chỉ gồm a-z, 0-9, '-', '/' (vd ko-sync/dev)");
        }
        if (perMinute < 1 || perDay < perMinute || maxUnattached < 1 || rejectLockout < 1 || cleanupBatch < 1) {
            throw new IllegalArgumentException("Giới hạn upload không hợp lệ");
        }
        if (usageWarnPercent <= 0 || usageBlockPercent < usageWarnPercent) {
            throw new IllegalArgumentException("Cần 0 < usage-warn-percent <= usage-block-percent");
        }
    }
}
