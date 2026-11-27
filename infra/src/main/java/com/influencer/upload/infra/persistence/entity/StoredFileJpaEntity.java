package com.influencer.upload.infra.persistence.entity;

import com.influencer.upload.core.domain.model.FileStatus;
import com.influencer.upload.core.domain.model.StoredFile;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Bảng {@code files} — metadata file trên Cloudinary (không lưu nội dung file). */
@Entity
@Table(name = "files")
public class StoredFileJpaEntity {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "owner_user_id")
    private UUID ownerUserId;

    @Column(name = "purpose", length = 40)
    private String purpose;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 20)
    private FileStatus status;

    @Column(name = "provider", length = 20)
    private String provider;

    @Column(name = "public_id", length = 300)
    private String publicId;

    @Column(name = "resource_type", length = 10)
    private String resourceType;

    @Column(name = "delivery_type", length = 20)
    private String deliveryType;

    @Column(name = "version")
    private Long version;

    @Column(name = "original_filename", length = 255)
    private String originalFilename;

    @Column(name = "content_type", length = 100)
    private String contentType;

    @Column(name = "format", length = 20)
    private String format;

    @Column(name = "declared_bytes")
    private Long declaredBytes;

    @Column(name = "bytes")
    private Long bytes;

    @Column(name = "duration_sec")
    private Double durationSec;

    @Column(name = "reject_reason", length = 255)
    private String rejectReason;

    @Column(name = "context_campaign_id")
    private UUID contextCampaignId;

    @Column(name = "context_task_id")
    private UUID contextTaskId;

    @Column(name = "entity_type", length = 40)
    private String entityType;

    @Column(name = "entity_id")
    private UUID entityId;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "ready_at")
    private Instant readyAt;

    @Column(name = "attached_at")
    private Instant attachedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "remote_deleted_at")
    private Instant remoteDeletedAt;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private String updatedBy;

    protected StoredFileJpaEntity() {
    }

    public static StoredFileJpaEntity from(StoredFile f) {
        StoredFileJpaEntity e = new StoredFileJpaEntity();
        e.id = f.id();
        e.ownerUserId = f.ownerUserId();
        e.purpose = f.purpose();
        e.status = f.status();
        e.provider = f.provider();
        e.publicId = f.publicId();
        e.resourceType = f.resourceType();
        e.deliveryType = f.deliveryType();
        e.version = f.version();
        e.originalFilename = f.originalFilename();
        e.contentType = f.contentType();
        e.format = f.format();
        e.declaredBytes = f.declaredBytes();
        e.bytes = f.bytes();
        e.durationSec = f.durationSec();
        e.rejectReason = f.rejectReason();
        e.contextCampaignId = f.contextCampaignId();
        e.contextTaskId = f.contextTaskId();
        e.entityType = f.entityType();
        e.entityId = f.entityId();
        e.expiresAt = f.expiresAt();
        e.readyAt = f.readyAt();
        e.attachedAt = f.attachedAt();
        e.deletedAt = f.deletedAt();
        e.remoteDeletedAt = f.remoteDeletedAt();
        e.createdAt = f.createdAt();
        e.createdBy = f.createdBy();
        e.updatedAt = f.updatedAt();
        e.updatedBy = f.updatedBy();
        return e;
    }

    public StoredFile toDomain() {
        return new StoredFile(id, ownerUserId, purpose, provider, publicId, resourceType, deliveryType,
                originalFilename, contentType, declaredBytes == null ? 0 : declaredBytes, contextCampaignId,
                contextTaskId, expiresAt, createdAt, createdBy, status)
                .restore(version, format, bytes, durationSec, rejectReason, entityType, entityId, readyAt,
                        attachedAt, deletedAt, remoteDeletedAt, updatedAt, updatedBy);
    }
}
