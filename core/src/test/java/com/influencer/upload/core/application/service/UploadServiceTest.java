package com.influencer.upload.core.application.service;

import com.influencer.upload.core.application.port.in.Actor;
import com.influencer.upload.core.application.port.in.AttachCommand;
import com.influencer.upload.core.application.port.in.CreateUploadCommand;
import com.influencer.upload.core.application.port.in.UploadTicket;
import com.influencer.upload.core.application.port.out.FileRepositoryPort;
import com.influencer.upload.core.application.port.out.MediaStoragePort;
import com.influencer.upload.core.application.port.out.TransactionRunner;
import com.influencer.upload.core.domain.exception.FileNotFoundException;
import com.influencer.upload.core.domain.exception.InvalidFileStateException;
import com.influencer.upload.core.domain.exception.OperationNotPermittedException;
import com.influencer.upload.core.domain.exception.QuotaExceededException;
import com.influencer.upload.core.domain.exception.StorageUnavailableException;
import com.influencer.upload.core.domain.exception.UploadRejectedException;
import com.influencer.upload.core.domain.model.FileStatus;
import com.influencer.upload.core.domain.model.PurposeRule;
import com.influencer.upload.core.domain.model.RemoteResource;
import com.influencer.upload.core.domain.model.StoredFile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UploadServiceTest {

    private static final long MB = 1024 * 1024;
    private static final UUID KOC = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();
    private static final UUID C1 = UUID.randomUUID();
    private static final UUID C2 = UUID.randomUUID();
    private static final UUID T1 = UUID.randomUUID();

    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-27T03:00:00Z"));
    private final InMemoryFiles files = new InMemoryFiles();
    private final FakeStorage storage = new FakeStorage();
    private final UploadLimits limits = new UploadLimits("ko-sync/test", Duration.ofHours(2), Duration.ofHours(24),
            10, 50, 10, 5, 80, 95, Duration.ofHours(1), 50);
    private final UsageGuard guard = new UsageGuard(95);
    private UploadService service;
    private FileMaintenanceService maintenance;

    @BeforeEach
    void setUp() {
        Map<String, PurposeRule> rules = Map.of(
                "CONTENT_DRAFT", new PurposeRule("CONTENT_DRAFT", "koc", Set.of("mp4"), 100 * MB, "video",
                        "drafts", true, 2048 * MB),
                "BUSINESS_CERTIFICATE", new PurposeRule("BUSINESS_CERTIFICATE", "business",
                        Set.of("jpg", "png", "pdf"), 5 * MB, "image", "certificates", false, 50 * MB));
        TransactionRunner tx = new TransactionRunner() {
            @Override
            public <T> T inTransaction(Supplier<T> work) {
                return work.get();
            }
        };
        service = new UploadService(rules, limits, files, storage, tx, clock, guard);
        maintenance = new FileMaintenanceService(files, storage, tx, clock, limits, guard);
    }

    private static Actor koc(UUID id) {
        return new Actor(id, "koc");
    }

    private UploadTicket draft(UUID campaign, UUID task) {
        return service.createUpload(koc(KOC),
                new CreateUploadCommand("CONTENT_DRAFT", "review.MP4", 40 * MB, "video/mp4", campaign, task));
    }

    @Test
    void createSignsUploadBoundToFileId() {
        UploadTicket t = draft(C1, T1);

        StoredFile f = files.byId.get(t.fileId());
        assertThat(f.status()).isEqualTo(FileStatus.PENDING);
        assertThat(f.publicId()).isEqualTo("ko-sync/test/drafts/" + t.fileId());
        assertThat(f.ownerUserId()).isEqualTo(KOC);
        assertThat(f.contextCampaignId()).isEqualTo(C1);
        assertThat(t.params()).containsEntry("public_id", f.publicId());
        assertThat(t.resourceType()).isEqualTo("video");
        assertThat(t.expiresAt()).isEqualTo(clock.instant().plus(Duration.ofHours(2)));
    }

    @Test
    void createValidatesRoleFormatSizeAndCampaign() {
        assertThatThrownBy(() -> service.createUpload(new Actor(KOC, "business"),
                new CreateUploadCommand("CONTENT_DRAFT", "a.mp4", MB, null, C1, null)))
                .isInstanceOf(OperationNotPermittedException.class);
        assertThatThrownBy(() -> service.createUpload(koc(KOC),
                new CreateUploadCommand("CONTENT_DRAFT", "a.mov", MB, null, C1, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.createUpload(koc(KOC),
                new CreateUploadCommand("CONTENT_DRAFT", "a.mp4", 101 * MB, null, C1, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.createUpload(koc(KOC),
                new CreateUploadCommand("CONTENT_DRAFT", "a.mp4", MB, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.createUpload(koc(KOC),
                new CreateUploadCommand("AVATAR", "a.png", MB, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);
        // jpeg = jpg
        service.createUpload(new Actor(OTHER, "business"),
                new CreateUploadCommand("BUSINESS_CERTIFICATE", "giay.JPEG", MB, "image/jpeg", null, null));
    }

    @Test
    void sameContextReplacesOldUnattachedFileOtherCampaignsUntouched() {
        UploadTicket first = draft(C1, T1);
        UploadTicket other = draft(C2, null);
        UploadTicket second = draft(C1, T1);

        assertThat(files.byId.get(first.fileId()).status()).isEqualTo(FileStatus.EXPIRED);
        assertThat(files.byId.get(other.fileId()).status()).isEqualTo(FileStatus.PENDING);
        assertThat(files.byId.get(second.fileId()).status()).isEqualTo(FileStatus.PENDING);
        assertThat(service.listUnattached(koc(KOC), "CONTENT_DRAFT", C1, T1))
                .extracting(StoredFile::id).containsExactly(second.fileId());
        assertThat(service.listUnattached(koc(OTHER), "CONTENT_DRAFT", C1, T1)).isEmpty();
    }

    @Test
    void quotasPerMinuteAndUnattachedAndDailyBytes() {
        for (int i = 0; i < 10; i++) {
            draft(UUID.randomUUID(), null);
        }
        assertThatThrownBy(() -> draft(UUID.randomUUID(), null)).isInstanceOf(QuotaExceededException.class)
                .hasMessageContaining("quá nhanh");

        clock.advance(Duration.ofMinutes(2));
        // 10 file chưa gắn trên 10 campaign → chạm trần chung
        assertThatThrownBy(() -> draft(UUID.randomUUID(), null)).isInstanceOf(QuotaExceededException.class)
                .hasMessageContaining("chưa nộp");

        UUID biz = UUID.randomUUID();
        Actor business = new Actor(biz, "business");
        for (int i = 0; i < 10; i++) {
            service.createUpload(business,
                    new CreateUploadCommand("BUSINESS_CERTIFICATE", "g.pdf", 5 * MB, null, null, null));
        }
        clock.advance(Duration.ofMinutes(2));
        assertThatThrownBy(() -> service.createUpload(business,
                new CreateUploadCommand("BUSINESS_CERTIFICATE", "g.pdf", MB, null, null, null)))
                .isInstanceOf(QuotaExceededException.class).hasMessageContaining("dung lượng");
    }

    @Test
    void completeAttachSignedUrlDelete() {
        UploadTicket t = draft(C1, T1);
        assertThatThrownBy(() -> service.complete(koc(KOC), t.fileId()))
                .isInstanceOf(InvalidFileStateException.class).hasMessageContaining("Chưa thấy");
        assertThatThrownBy(() -> service.complete(koc(OTHER), t.fileId()))
                .isInstanceOf(FileNotFoundException.class);

        storage.put(t.params().get("public_id"), new RemoteResource(39 * MB, "mp4", "video", 7, 45.5));
        StoredFile ready = service.complete(koc(KOC), t.fileId());
        assertThat(ready.status()).isEqualTo(FileStatus.READY);
        assertThat(ready.bytes()).isEqualTo(39 * MB);
        assertThat(ready.durationSec()).isEqualTo(45.5);
        assertThat(service.complete(koc(KOC), t.fileId()).status()).isEqualTo(FileStatus.READY);

        UUID draftId = UUID.randomUUID();
        assertThatThrownBy(() -> service.attach(t.fileId(),
                new AttachCommand(OTHER, "CONTENT_DRAFT", "CONTENT_DRAFT", draftId, C1, T1), "content-service"))
                .isInstanceOf(OperationNotPermittedException.class);
        assertThatThrownBy(() -> service.attach(t.fileId(),
                new AttachCommand(KOC, "CONTENT_DRAFT", "CONTENT_DRAFT", draftId, C2, T1), "content-service"))
                .isInstanceOf(OperationNotPermittedException.class).hasMessageContaining("campaign khác");
        assertThatThrownBy(() -> service.attach(t.fileId(),
                new AttachCommand(KOC, "BUSINESS_CERTIFICATE", "CONTENT_DRAFT", draftId, C1, T1), "content-service"))
                .isInstanceOf(OperationNotPermittedException.class);

        AttachCommand ok = new AttachCommand(KOC, "CONTENT_DRAFT", "CONTENT_DRAFT", draftId, C1, T1);
        StoredFile attached = service.attach(t.fileId(), ok, "content-service");
        assertThat(attached.status()).isEqualTo(FileStatus.ATTACHED);
        assertThat(attached.updatedBy()).isEqualTo("service:content-service");
        assertThat(service.attach(t.fileId(), ok, "content-service").entityId()).isEqualTo(draftId);
        assertThatThrownBy(() -> service.attach(t.fileId(),
                new AttachCommand(KOC, "CONTENT_DRAFT", "CONTENT_DRAFT", UUID.randomUUID(), C1, T1), "x"))
                .isInstanceOf(InvalidFileStateException.class);

        var url = service.signedUrl(t.fileId(), Duration.ofDays(1), false);
        assertThat(url.expiresAt()).isEqualTo(clock.instant().plus(Duration.ofHours(1)));   // kẹp theo maxUrlTtl
        assertThat(url.url()).contains("format=mp4");

        service.delete(t.fileId(), "content-service");
        StoredFile deleted = files.byId.get(t.fileId());
        assertThat(deleted.status()).isEqualTo(FileStatus.DELETED);
        assertThat(deleted.remoteDeletedAt()).isNotNull();
        assertThat(storage.destroyed).contains(t.params().get("public_id"));
        assertThatThrownBy(() -> service.signedUrl(t.fileId(), null, false))
                .isInstanceOf(InvalidFileStateException.class);
    }

    @Test
    void completeRejectsWrongFileAndLocksOutAfterRepeatedRejects() {
        for (int i = 0; i < 5; i++) {
            UploadTicket t = draft(UUID.randomUUID(), null);
            storage.put(t.params().get("public_id"), new RemoteResource(150 * MB, "mp4", "video", 1, null));
            assertThatThrownBy(() -> service.complete(koc(KOC), t.fileId()))
                    .isInstanceOf(UploadRejectedException.class).hasMessageContaining("100 MB");
            StoredFile f = files.byId.get(t.fileId());
            assertThat(f.status()).isEqualTo(FileStatus.REJECTED);
            assertThat(f.remoteDeletedAt()).isNotNull();
        }
        assertThatThrownBy(() -> draft(UUID.randomUUID(), null))
                .isInstanceOf(QuotaExceededException.class).hasMessageContaining("từ chối");
    }

    @Test
    void storageNotConfiguredOrUsageBreakerBlocksNewUploads() {
        storage.configured = false;
        assertThatThrownBy(() -> draft(C1, null)).isInstanceOf(StorageUnavailableException.class);
        storage.configured = true;

        storage.usage = 96;
        maintenance.refreshUsage();
        assertThatThrownBy(() -> draft(C1, null)).isInstanceOf(StorageUnavailableException.class)
                .hasMessageContaining("sắp đầy");
        storage.usage = 50;
        maintenance.refreshUsage();
        draft(C1, null);
    }

    @Test
    void cleanupExpiresPendingAndStaleReadyThenDestroysRemote() {
        UploadTicket pending = draft(C1, null);
        UploadTicket ready = draft(C2, null);
        storage.put(ready.params().get("public_id"), new RemoteResource(MB, "mp4", "video", 1, null));
        service.complete(koc(KOC), ready.fileId());

        clock.advance(Duration.ofHours(3));
        assertThat(maintenance.cleanup()).isEqualTo(2);   // pending hết hạn + xoá remote của nó
        assertThat(files.byId.get(pending.fileId()).status()).isEqualTo(FileStatus.EXPIRED);
        assertThat(files.byId.get(ready.fileId()).status()).isEqualTo(FileStatus.READY);

        clock.advance(Duration.ofHours(24));
        maintenance.cleanup();
        StoredFile stale = files.byId.get(ready.fileId());
        assertThat(stale.status()).isEqualTo(FileStatus.EXPIRED);
        assertThat(stale.remoteDeletedAt()).isNotNull();
        assertThat(storage.destroyed).contains(ready.params().get("public_id"));
    }

    // ------------------------------------------------------------------ replace (event upload.file-replaced)

    private StoredFile attachedCert(UUID owner, UUID entityId) {
        UploadTicket t = service.createUpload(new Actor(owner, "business"),
                new CreateUploadCommand("BUSINESS_CERTIFICATE", "giay.pdf", MB, "application/pdf", null, null));
        storage.put(t.params().get("public_id"), new RemoteResource(MB, "pdf", "image", 1, null));
        service.complete(new Actor(owner, "business"), t.fileId());
        return service.attach(t.fileId(),
                new AttachCommand(owner, "BUSINESS_CERTIFICATE", "certificate", entityId, null, null), "business-service");
    }

    @Test
    void replaceDeletesOldAndDestroysRemoteIdempotent() {
        UUID cert = UUID.randomUUID();
        StoredFile oldFile = attachedCert(OTHER, cert);
        StoredFile newFile = attachedCert(OTHER, cert);
        var cmd = new com.influencer.upload.core.application.port.in.ReplaceCommand(
                oldFile.id(), newFile.id(), "certificate", cert, OTHER);

        assertThat(service.replace(cmd, "business-service")).isTrue();
        StoredFile gone = files.byId.get(oldFile.id());
        assertThat(gone.status()).isEqualTo(FileStatus.DELETED);
        assertThat(gone.remoteDeletedAt()).isNotNull();
        assertThat(storage.destroyed).containsExactly(oldFile.publicId());
        assertThat(files.byId.get(newFile.id()).status()).isEqualTo(FileStatus.ATTACHED);

        assertThat(service.replace(cmd, "business-service")).isFalse();   // event gửi lại
        assertThat(storage.destroyed).hasSize(1);
    }

    @Test
    void replaceRefusesMismatchedFiles() {
        UUID cert = UUID.randomUUID();
        StoredFile oldFile = attachedCert(OTHER, cert);
        StoredFile otherEntity = attachedCert(OTHER, UUID.randomUUID());
        UUID stranger = UUID.randomUUID();
        StoredFile strangersFile = attachedCert(stranger, cert);

        // file mới gắn vào bản ghi khác
        assertThatThrownBy(() -> service.replace(new com.influencer.upload.core.application.port.in.ReplaceCommand(
                oldFile.id(), otherEntity.id(), "certificate", cert, OTHER), "x"))
                .isInstanceOf(OperationNotPermittedException.class);
        // file cũ không thuộc bản ghi trong event
        assertThatThrownBy(() -> service.replace(new com.influencer.upload.core.application.port.in.ReplaceCommand(
                otherEntity.id(), oldFile.id(), "certificate", cert, OTHER), "x"))
                .isInstanceOf(OperationNotPermittedException.class);
        // file của người khác
        assertThatThrownBy(() -> service.replace(new com.influencer.upload.core.application.port.in.ReplaceCommand(
                strangersFile.id(), oldFile.id(), "certificate", cert, OTHER), "x"))
                .isInstanceOf(OperationNotPermittedException.class);
        assertThatThrownBy(() -> service.replace(new com.influencer.upload.core.application.port.in.ReplaceCommand(
                UUID.randomUUID(), oldFile.id(), "certificate", cert, OTHER), "x"))
                .isInstanceOf(FileNotFoundException.class);
        assertThatThrownBy(() -> service.replace(new com.influencer.upload.core.application.port.in.ReplaceCommand(
                oldFile.id(), oldFile.id(), "certificate", cert, OTHER), "x"))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(files.byId.get(oldFile.id()).status()).isEqualTo(FileStatus.ATTACHED);
        assertThat(storage.destroyed).isEmpty();
    }

    // ------------------------------------------------------------------ fakes

    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    static final class FakeStorage implements MediaStoragePort {
        final Map<String, RemoteResource> objects = new HashMap<>();
        final List<String> destroyed = new ArrayList<>();
        boolean configured = true;
        double usage = 10;

        void put(String publicId, RemoteResource r) {
            objects.put(publicId, r);
        }

        @Override
        public boolean configured() {
            return configured;
        }

        @Override
        public UploadForm signUpload(String publicId, String resourceType, Set<String> formats, Instant timestamp) {
            return new UploadForm("https://upload.test/" + resourceType,
                    Map.of("public_id", publicId, "signature", "sig"));
        }

        @Override
        public Optional<RemoteResource> find(String publicId, String resourceType) {
            return Optional.ofNullable(objects.get(publicId));
        }

        @Override
        public void destroy(String publicId, String resourceType) {
            objects.remove(publicId);
            destroyed.add(publicId);
        }

        @Override
        public String downloadUrl(String publicId, String resourceType, String format, Instant expiresAt,
                                  boolean attachment) {
            return "https://dl.test/" + publicId + "?format=" + format + "&expires_at=" + expiresAt.getEpochSecond();
        }

        @Override
        public OptionalDouble usagePercent() {
            return OptionalDouble.of(usage);
        }
    }

    static final class InMemoryFiles implements FileRepositoryPort {
        final Map<UUID, StoredFile> byId = new HashMap<>();

        @Override
        public StoredFile save(StoredFile file) {
            byId.put(file.id(), file);
            return file;
        }

        @Override
        public Optional<StoredFile> findById(UUID id) {
            return Optional.ofNullable(byId.get(id));
        }

        @Override
        public Optional<StoredFile> findByIdForUpdate(UUID id) {
            return findById(id);
        }

        @Override
        public long countCreatedSince(UUID owner, Instant since) {
            return byId.values().stream().filter(f -> f.ownerUserId().equals(owner) && !f.createdAt().isBefore(since))
                    .count();
        }

        @Override
        public long sumDeclaredBytesSince(UUID owner, String purpose, Instant since) {
            return byId.values().stream().filter(f -> f.ownerUserId().equals(owner) && f.purpose().equals(purpose)
                    && !f.createdAt().isBefore(since)).mapToLong(StoredFile::declaredBytes).sum();
        }

        @Override
        public long countByStatusSince(UUID owner, FileStatus status, Instant since) {
            return byId.values().stream().filter(f -> f.ownerUserId().equals(owner) && f.status() == status
                    && !f.updatedAt().isBefore(since)).count();
        }

        @Override
        public long countUnattached(UUID owner) {
            return byId.values().stream().filter(f -> f.ownerUserId().equals(owner) && f.status().unattached())
                    .count();
        }

        @Override
        public List<StoredFile> findUnattached(UUID owner, String purpose, UUID campaignId, UUID taskId) {
            return byId.values().stream().filter(f -> f.ownerUserId().equals(owner) && f.purpose().equals(purpose)
                    && f.status().unattached() && Objects.equals(f.contextCampaignId(), campaignId)
                    && Objects.equals(f.contextTaskId(), taskId)).toList();
        }

        @Override
        public List<StoredFile> findPendingExpiredBefore(Instant now, int limit) {
            return byId.values().stream().filter(f -> f.status() == FileStatus.PENDING && f.expiresAt().isBefore(now))
                    .limit(limit).toList();
        }

        @Override
        public List<StoredFile> findReadyBefore(Instant before, int limit) {
            return byId.values().stream().filter(f -> f.status() == FileStatus.READY && f.readyAt().isBefore(before))
                    .limit(limit).toList();
        }

        @Override
        public List<StoredFile> findAwaitingRemoteDelete(int limit) {
            return byId.values().stream().filter(f -> f.status().terminal() && f.remoteDeletedAt() == null)
                    .limit(limit).toList();
        }
    }
}
