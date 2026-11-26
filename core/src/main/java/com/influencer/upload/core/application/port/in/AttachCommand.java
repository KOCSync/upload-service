package com.influencer.upload.core.application.port.in;

import java.util.UUID;

/**
 * Service nghiệp vụ gắn file vào bản ghi của nó.
 *
 * @param ownerUserId người gọi API nghiệp vụ (từ JWT ở service đó) — phải là chủ file
 * @param campaignId  ngữ cảnh của bản ghi; phải khớp ngữ cảnh lúc xin chữ ký (nếu file có)
 */
public record AttachCommand(UUID ownerUserId, String purpose, String entityType, UUID entityId,
                            UUID campaignId, UUID taskId) {
}
