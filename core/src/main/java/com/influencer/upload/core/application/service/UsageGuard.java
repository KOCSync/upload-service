package com.influencer.upload.core.application.service;

import java.util.OptionalDouble;

/**
 * Cầu dao dung lượng: job đọc mức dùng gói Cloudinary mỗi giờ, quá ngưỡng thì ngừng cấp chữ ký.
 * Không đọc được thì giữ số cũ (không tự mở / tự ngắt vì lỗi mạng).
 */
public class UsageGuard {

    private final double blockPercent;
    private volatile Double lastPercent;

    public UsageGuard(double blockPercent) {
        this.blockPercent = blockPercent;
    }

    public void update(OptionalDouble percent) {
        if (percent.isPresent()) {
            lastPercent = percent.getAsDouble();
        }
    }

    public boolean blocked() {
        Double p = lastPercent;
        return p != null && p >= blockPercent;
    }

    public Double lastPercent() {
        return lastPercent;
    }
}
