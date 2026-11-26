package com.influencer.upload.api.web.dto;

import com.influencer.upload.core.application.port.in.CreateUploadCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * @param purpose CONTENT_DRAFT (KOC, bắt buộc campaignId) hoặc BUSINESS_CERTIFICATE (doanh nghiệp)
 * @param size    dung lượng file (byte)
 */
public record CreateUploadRequest(@NotBlank @Size(max = 40) String purpose,
                                  @NotBlank @Size(max = 255) String filename,
                                  @Positive long size,
                                  @Size(max = 100) String contentType,
                                  UUID campaignId,
                                  UUID taskId) {

    public CreateUploadCommand toCommand() {
        return new CreateUploadCommand(purpose, filename, size, contentType, campaignId, taskId);
    }
}
