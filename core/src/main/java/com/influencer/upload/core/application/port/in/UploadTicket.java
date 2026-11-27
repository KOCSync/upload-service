package com.influencer.upload.core.application.port.in;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Trả cho trình duyệt: POST multipart lên {@code uploadUrl} với mọi cặp trong {@code params} + {@code file}.
 * Video lớn: chia chunk (header X-Unique-Upload-Id + Content-Range), mọi chunk gửi cùng params.
 *
 * @param expiresAt hạn gọi complete; chữ ký Cloudinary chỉ hợp lệ 1 giờ từ timestamp
 */
public record UploadTicket(UUID fileId, String uploadUrl, Map<String, String> params, String resourceType,
                           long maxBytes, Instant expiresAt) {
}
