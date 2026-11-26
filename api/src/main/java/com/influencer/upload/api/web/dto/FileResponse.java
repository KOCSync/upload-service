package com.influencer.upload.api.web.dto;

import com.influencer.upload.core.domain.model.FileStatus;
import com.influencer.upload.core.domain.model.StoredFile;

import java.time.Instant;
import java.util.UUID;

/** File của chính người gọi (không lộ public_id trên Cloudinary). */
public record FileResponse(UUID fileId, String purpose, FileStatus status, String originalFilename, String format,
                           Long bytes, Double durationSec, UUID campaignId, UUID taskId, Instant expiresAt,
                           Instant createdAt) {

    public static FileResponse of(StoredFile f) {
        return new FileResponse(f.id(), f.purpose(), f.status(), f.originalFilename(), f.format(), f.bytes(),
                f.durationSec(), f.contextCampaignId(), f.contextTaskId(),
                f.status() == FileStatus.PENDING ? f.expiresAt() : null, f.createdAt());
    }
}
