package com.influencer.upload.core.application.port.in;

import java.util.UUID;

/**
 * Xin chữ ký upload.
 *
 * @param size       dung lượng khai báo (byte) — kiểm lại bằng số thật của Cloudinary ở bước complete
 * @param campaignId ngữ cảnh; bắt buộc với purpose có requiresCampaign
 */
public record CreateUploadCommand(String purpose, String filename, long size, String contentType,
                                  UUID campaignId, UUID taskId) {
}
