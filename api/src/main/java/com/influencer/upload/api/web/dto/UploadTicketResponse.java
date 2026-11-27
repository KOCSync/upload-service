package com.influencer.upload.api.web.dto;

import com.influencer.upload.core.application.port.in.UploadTicket;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Trình duyệt POST multipart lên {@code uploadUrl}: mọi cặp trong {@code params} + trường {@code file}.
 * File lớn hơn 20 MB nên chia chunk (mỗi chunk tối thiểu 5 MB trừ chunk cuối, header X-Unique-Upload-Id +
 * Content-Range, mọi chunk gửi cùng params). Xong gọi POST /api/v1/uploads/{fileId}/complete trước expiresAt.
 */
public record UploadTicketResponse(UUID fileId, String uploadUrl, Map<String, String> params, String resourceType,
                                   long maxBytes, Instant expiresAt) {

    public static UploadTicketResponse of(UploadTicket t) {
        return new UploadTicketResponse(t.fileId(), t.uploadUrl(), t.params(), t.resourceType(), t.maxBytes(),
                t.expiresAt());
    }
}
