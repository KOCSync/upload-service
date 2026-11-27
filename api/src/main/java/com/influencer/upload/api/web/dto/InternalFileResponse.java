package com.influencer.upload.api.web.dto;

import com.influencer.upload.core.domain.model.FileStatus;
import com.influencer.upload.core.domain.model.StoredFile;

import java.time.Instant;
import java.util.UUID;

public record InternalFileResponse(UUID fileId, UUID ownerUserId, String purpose, FileStatus status,
                                   String originalFilename, String contentType, String format, Long bytes,
                                   Double durationSec, UUID campaignId, UUID taskId, String entityType,
                                   UUID entityId, Instant readyAt, Instant attachedAt) {

    public static InternalFileResponse of(StoredFile f) {
        return new InternalFileResponse(f.id(), f.ownerUserId(), f.purpose(), f.status(), f.originalFilename(),
                f.contentType(), f.format(), f.bytes(), f.durationSec(), f.contextCampaignId(), f.contextTaskId(),
                f.entityType(), f.entityId(), f.readyAt(), f.attachedAt());
    }
}
