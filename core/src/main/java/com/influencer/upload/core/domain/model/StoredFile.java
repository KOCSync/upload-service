package com.influencer.upload.core.domain.model;

import com.influencer.upload.core.domain.exception.InvalidFileStateException;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Một file do người dùng upload lên Cloudinary. DB chỉ giữ metadata, không giữ nội dung. */
public class StoredFile {

    private final UUID id;
    private final UUID ownerUserId;
    private final String purpose;
    private final String provider;
    private final String publicId;
    private final String resourceType;
    private final String deliveryType;
    private final String originalFilename;
    private final String contentType;
    private final long declaredBytes;
    private final UUID contextCampaignId;
    private final UUID contextTaskId;
    private final Instant expiresAt;
    private final Instant createdAt;
    private final String createdBy;

    private FileStatus status;
    private Long version;
    private String format;
    private Long bytes;
    private Double durationSec;
    private String rejectReason;
    private String entityType;
    private UUID entityId;
    private Instant readyAt;
    private Instant attachedAt;
    private Instant deletedAt;
    private Instant remoteDeletedAt;
    private Instant updatedAt;
    private String updatedBy;

    @SuppressWarnings("java:S107")
    public StoredFile(UUID id, UUID ownerUserId, String purpose, String provider, String publicId,
                      String resourceType, String deliveryType, String originalFilename, String contentType,
                      long declaredBytes, UUID contextCampaignId, UUID contextTaskId, Instant expiresAt,
                      Instant createdAt, String createdBy, FileStatus status) {
        this.id = Objects.requireNonNull(id);
        this.ownerUserId = Objects.requireNonNull(ownerUserId);
        this.purpose = purpose;
        this.provider = provider;
        this.publicId = publicId;
        this.resourceType = resourceType;
        this.deliveryType = deliveryType;
        this.originalFilename = originalFilename;
        this.contentType = contentType;
        this.declaredBytes = declaredBytes;
        this.contextCampaignId = contextCampaignId;
        this.contextTaskId = contextTaskId;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.status = status;
        this.updatedAt = createdAt;
        this.updatedBy = createdBy;
    }

    /** Khôi phục các trường thay đổi theo vòng đời (adapter persistence dùng). */
    @SuppressWarnings("java:S107")
    public StoredFile restore(Long version, String format, Long bytes, Double durationSec, String rejectReason,
                              String entityType, UUID entityId, Instant readyAt, Instant attachedAt,
                              Instant deletedAt, Instant remoteDeletedAt, Instant updatedAt, String updatedBy) {
        this.version = version;
        this.format = format;
        this.bytes = bytes;
        this.durationSec = durationSec;
        this.rejectReason = rejectReason;
        this.entityType = entityType;
        this.entityId = entityId;
        this.readyAt = readyAt;
        this.attachedAt = attachedAt;
        this.deletedAt = deletedAt;
        this.remoteDeletedAt = remoteDeletedAt;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
        return this;
    }

    public void markReady(RemoteResource remote, Instant now, String actor) {
        require(FileStatus.PENDING, "complete");
        this.version = remote.version();
        this.format = remote.format();
        this.bytes = remote.bytes();
        this.durationSec = remote.durationSec();
        this.readyAt = now;
        move(FileStatus.READY, now, actor);
    }

    public void reject(String reason, RemoteResource remote, Instant now, String actor) {
        require(FileStatus.PENDING, "reject");
        if (remote != null) {
            this.format = remote.format();
            this.bytes = remote.bytes();
        }
        this.rejectReason = reason;
        move(FileStatus.REJECTED, now, actor);
    }

    public void expire(Instant now, String actor) {
        if (!status.unattached()) {
            throw new InvalidFileStateException("Chỉ file chưa gắn mới hết hạn được (đang " + status + ")");
        }
        move(FileStatus.EXPIRED, now, actor);
    }

    public void attach(String entityType, UUID entityId, Instant now, String actor) {
        require(FileStatus.READY, "attach");
        this.entityType = entityType;
        this.entityId = entityId;
        this.attachedAt = now;
        move(FileStatus.ATTACHED, now, actor);
    }

    /** Xoá theo yêu cầu nghiệp vụ. File đã ở trạng thái cuối thì giữ nguyên (idempotent). */
    public boolean delete(Instant now, String actor) {
        if (status.terminal()) {
            return false;
        }
        this.deletedAt = now;
        move(FileStatus.DELETED, now, actor);
        return true;
    }

    public void markRemoteDeleted(Instant now, String actor) {
        this.remoteDeletedAt = now;
        this.updatedAt = now;
        this.updatedBy = actor;
    }

    public boolean attachedTo(String entityType, UUID entityId) {
        return status == FileStatus.ATTACHED && Objects.equals(this.entityType, entityType)
                && Objects.equals(this.entityId, entityId);
    }

    private void require(FileStatus expected, String action) {
        if (status != expected) {
            throw new InvalidFileStateException("Không thể " + action + " file đang " + status);
        }
    }

    private void move(FileStatus next, Instant now, String actor) {
        this.status = next;
        this.updatedAt = now;
        this.updatedBy = actor;
    }

    public UUID id() { return id; }
    public UUID ownerUserId() { return ownerUserId; }
    public String purpose() { return purpose; }
    public String provider() { return provider; }
    public String publicId() { return publicId; }
    public String resourceType() { return resourceType; }
    public String deliveryType() { return deliveryType; }
    public String originalFilename() { return originalFilename; }
    public String contentType() { return contentType; }
    public long declaredBytes() { return declaredBytes; }
    public UUID contextCampaignId() { return contextCampaignId; }
    public UUID contextTaskId() { return contextTaskId; }
    public Instant expiresAt() { return expiresAt; }
    public Instant createdAt() { return createdAt; }
    public String createdBy() { return createdBy; }
    public FileStatus status() { return status; }
    public Long version() { return version; }
    public String format() { return format; }
    public Long bytes() { return bytes; }
    public Double durationSec() { return durationSec; }
    public String rejectReason() { return rejectReason; }
    public String entityType() { return entityType; }
    public UUID entityId() { return entityId; }
    public Instant readyAt() { return readyAt; }
    public Instant attachedAt() { return attachedAt; }
    public Instant deletedAt() { return deletedAt; }
    public Instant remoteDeletedAt() { return remoteDeletedAt; }
    public Instant updatedAt() { return updatedAt; }
    public String updatedBy() { return updatedBy; }
}
