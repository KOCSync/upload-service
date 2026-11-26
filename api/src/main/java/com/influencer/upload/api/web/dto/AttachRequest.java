package com.influencer.upload.api.web.dto;

import com.influencer.upload.core.application.port.in.AttachCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * @param ownerUserId người gọi API nghiệp vụ (sub trong JWT ở service đó)
 * @param entityType  vd CONTENT_DRAFT, BUSINESS_CERTIFICATE
 */
public record AttachRequest(@NotNull UUID ownerUserId,
                            @NotBlank @Size(max = 40) String purpose,
                            @NotBlank @Size(max = 40) String entityType,
                            @NotNull UUID entityId,
                            UUID campaignId,
                            UUID taskId) {

    public AttachCommand toCommand() {
        return new AttachCommand(ownerUserId, purpose, entityType, entityId, campaignId, taskId);
    }
}
