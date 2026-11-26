package com.influencer.upload.core.domain.model;

/**
 * Thông tin thật của object trên Cloudinary (Admin API), dùng ở bước complete.
 *
 * @param durationSec null nếu không phải video hoặc Cloudinary không trả
 */
public record RemoteResource(long bytes, String format, String resourceType, long version, Double durationSec) {
}
