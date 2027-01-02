package com.influencer.upload.core.application.service;

import com.influencer.upload.core.application.port.in.Actor;
import com.influencer.upload.core.application.port.in.AttachCommand;
import com.influencer.upload.core.application.port.in.CreateUploadCommand;
import com.influencer.upload.core.application.port.in.InternalFileUseCase;
import com.influencer.upload.core.application.port.in.ReplaceCommand;
import com.influencer.upload.core.application.port.in.SignedUrl;
import com.influencer.upload.core.application.port.in.UploadTicket;
import com.influencer.upload.core.application.port.in.UploadUseCase;
import com.influencer.upload.core.application.port.out.FileRepositoryPort;
import com.influencer.upload.core.application.port.out.MediaStoragePort;
import com.influencer.upload.core.application.port.out.TransactionRunner;
import com.influencer.upload.core.domain.exception.DomainException;
import com.influencer.upload.core.domain.exception.EmptyFileException;
import com.influencer.upload.core.domain.exception.FileNotFoundException;
import com.influencer.upload.core.domain.exception.FileSignatureMismatchException;
import com.influencer.upload.core.domain.exception.InvalidFileStateException;
import com.influencer.upload.core.domain.exception.OperationNotPermittedException;
import com.influencer.upload.core.domain.exception.QuotaExceededException;
import com.influencer.upload.core.domain.exception.StorageUnavailableException;
import com.influencer.upload.core.domain.exception.UploadRejectedException;
import com.influencer.upload.core.domain.model.FileSignature;
import com.influencer.upload.core.domain.model.FileStatus;
import com.influencer.upload.core.domain.model.PurposeRule;
import com.influencer.upload.core.domain.model.RemoteResource;
import com.influencer.upload.core.domain.model.StoredFile;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Cấp chữ ký upload thẳng lên Cloudinary, xác nhận file thật, gắn file vào nghiệp vụ, cấp link tải có hạn.
 * File không bao giờ đi qua service này.
 */
public class UploadService implements UploadUseCase, InternalFileUseCase {

    static final String PROVIDER = "CLOUDINARY";
    static final String DELIVERY_TYPE = "private";
    private static final Duration MIN_URL_TTL = Duration.ofSeconds(60);
    private static final System.Logger log = System.getLogger(UploadService.class.getName());

    private final Map<String, PurposeRule> rules;
    private final UploadLimits limits;
    private final FileRepositoryPort files;
    private final MediaStoragePort storage;
    private final TransactionRunner tx;
    private final Clock clock;
    private final UsageGuard usageGuard;

    @SuppressWarnings("java:S107")
    public UploadService(Map<String, PurposeRule> rules, UploadLimits limits, FileRepositoryPort files,
                         MediaStoragePort storage, TransactionRunner tx, Clock clock, UsageGuard usageGuard) {
        this.rules = Map.copyOf(rules);
        this.limits = limits;
        this.files = files;
        this.storage = storage;
        this.tx = tx;
        this.clock = clock;
        this.usageGuard = usageGuard;
    }

    // ------------------------------------------------------------------ API cho trình duyệt

    @Override
    public UploadTicket createUpload(Actor actor, CreateUploadCommand command) {
        PurposeRule rule = rule(command.purpose());
        if (actor.role() == null || !rule.role().equalsIgnoreCase(actor.role())) {
            throw new OperationNotPermittedException("Tài khoản này không được upload loại file " + rule.purpose());
        }
        requireStorage();
        if (usageGuard.blocked()) {
            throw new StorageUnavailableException("Kho lưu trữ sắp đầy, tạm ngừng nhận file — báo quản trị viên");
        }
        String ext = PurposeRule.extensionOf(command.filename());
        if (!rule.allows(ext)) {
            throw new IllegalArgumentException("Chỉ nhận file " + String.join(", ", rule.formats().stream().sorted().toList()));
        }
        if (command.size() <= 0 || command.size() > rule.maxBytes()) {
            throw new IllegalArgumentException("File tối đa " + megabytes(rule.maxBytes()) + " MB");
        }
        if (rule.requiresCampaign() && command.campaignId() == null) {
            throw new IllegalArgumentException("campaignId bắt buộc với " + rule.purpose());
        }

        Instant now = clock.instant();
        UUID id = UUID.randomUUID();
        String publicId = limits.folderPrefix() + "/" + rule.folder() + "/" + id;
        String who = user(actor.userId());
        StoredFile created = tx.inTransaction(() -> {
            checkQuota(actor.userId(), rule, command.size(), now);
            // Mỗi ngữ cảnh (campaign + task) chỉ 1 file chưa gắn: chọn file khác thì file cũ hết hạn, job dọn xoá
            for (StoredFile old : files.findUnattached(actor.userId(), rule.purpose(),
                    command.campaignId(), command.taskId())) {
                old.expire(now, who);
                files.save(old);
            }
            if (files.countUnattached(actor.userId()) >= limits.maxUnattached()) {
                throw new QuotaExceededException("Đang có quá nhiều file tải lên mà chưa nộp — nộp hoặc chờ hệ thống dọn");
            }
            return files.save(new StoredFile(id, actor.userId(), rule.purpose(), PROVIDER, publicId,
                    rule.resourceType(), DELIVERY_TYPE, cleanFilename(command.filename()),
                    cleanContentType(command.contentType()), command.size(), command.campaignId(),
                    command.taskId(), now.plus(limits.pendingTtl()), now, who, FileStatus.PENDING));
        });
        MediaStoragePort.UploadForm form = storage.signUpload(publicId, rule.resourceType(), rule.formats(), now);
        return new UploadTicket(created.id(), form.url(), form.params(), rule.resourceType(), rule.maxBytes(),
                created.expiresAt());
    }

    @Override
    public StoredFile complete(Actor actor, UUID fileId) {
        StoredFile file = owned(actor, fileId);
        if (file.status() == FileStatus.READY) {
            return file;
        }
        if (file.status() != FileStatus.PENDING) {
            throw new InvalidFileStateException("File đang " + file.status() + ", không xác nhận được");
        }
        if (clock.instant().isAfter(file.expiresAt())) {
            throw new InvalidFileStateException("Phiên tải lên đã hết hạn — tải lại file");
        }
        requireStorage();
        PurposeRule rule = rule(file.purpose());
        RemoteResource remote = storage.find(file.publicId(), file.resourceType())
                .orElseThrow(() -> new InvalidFileStateException("Chưa thấy file trên kho lưu trữ — tải lên chưa xong"));

        String reason = violation(rule, remote);
        String who = user(actor.userId());
        if (reason != null) {
            throw rejectAndDestroy(fileId, remote, who, new UploadRejectedException(reason));
        }
        DomainException badContent = contentViolation(rule, file, remote);
        if (badContent != null) {
            log.log(System.Logger.Level.INFO, "Từ chối file " + fileId + " (" + file.purpose() + "): "
                    + badContent.getMessage());
            throw rejectAndDestroy(fileId, remote, who, badContent);
        }
        return tx.inTransaction(() -> {
            StoredFile locked = lock(fileId);
            if (locked.status() == FileStatus.READY) {
                return locked;
            }
            locked.markReady(remote, clock.instant(), who);
            return files.save(locked);
        });
    }

    @Override
    public StoredFile get(Actor actor, UUID fileId) {
        return owned(actor, fileId);
    }

    @Override
    public List<StoredFile> listUnattached(Actor actor, String purpose, UUID campaignId, UUID taskId) {
        PurposeRule rule = rule(purpose);
        Instant now = clock.instant();
        return files.findUnattached(actor.userId(), rule.purpose(), campaignId, taskId).stream()
                .filter(f -> f.status() == FileStatus.READY || now.isBefore(f.expiresAt()))
                .toList();
    }

    // ------------------------------------------------------------------ API nội bộ

    @Override
    public StoredFile attach(UUID fileId, AttachCommand command, String caller) {
        if (command.ownerUserId() == null || command.entityType() == null || command.entityType().isBlank()
                || command.entityId() == null || command.purpose() == null) {
            throw new IllegalArgumentException("ownerUserId, purpose, entityType, entityId bắt buộc");
        }
        return tx.inTransaction(() -> {
            StoredFile file = lock(fileId);
            if (!file.ownerUserId().equals(command.ownerUserId())) {
                throw new OperationNotPermittedException("File không thuộc người dùng này");
            }
            if (!file.purpose().equals(command.purpose())) {
                throw new OperationNotPermittedException("File được tải lên cho mục đích khác");
            }
            if (file.attachedTo(command.entityType(), command.entityId())) {
                return file;   // gọi lại (retry) cùng bản ghi
            }
            if (file.contextCampaignId() != null && !file.contextCampaignId().equals(command.campaignId())) {
                throw new OperationNotPermittedException("File được tải lên cho campaign khác");
            }
            if (file.contextTaskId() != null && !file.contextTaskId().equals(command.taskId())) {
                throw new OperationNotPermittedException("File được tải lên cho nhiệm vụ khác");
            }
            file.attach(command.entityType(), command.entityId(), clock.instant(), service(caller));
            return files.save(file);
        });
    }

    @Override
    public StoredFile get(UUID fileId) {
        return files.findById(fileId).orElseThrow(FileNotFoundException::new);
    }

    @Override
    public SignedUrl signedUrl(UUID fileId, Duration ttl, boolean attachment) {
        StoredFile file = get(fileId);
        if (file.status() != FileStatus.ATTACHED && file.status() != FileStatus.READY) {
            throw new InvalidFileStateException("File đang " + file.status() + ", không cấp link được");
        }
        requireStorage();
        Duration effective = ttl == null ? Duration.ofMinutes(5) : ttl;
        if (effective.compareTo(MIN_URL_TTL) < 0) {
            effective = MIN_URL_TTL;
        }
        if (effective.compareTo(limits.maxUrlTtl()) > 0) {
            effective = limits.maxUrlTtl();
        }
        Instant expiresAt = clock.instant().plus(effective);
        return new SignedUrl(storage.downloadUrl(file.publicId(), file.resourceType(), file.format(), expiresAt,
                attachment), expiresAt);
    }

    @Override
    public void delete(UUID fileId, String caller) {
        String who = service(caller);
        StoredFile file = tx.inTransaction(() -> {
            StoredFile locked = lock(fileId);
            if (locked.delete(clock.instant(), who)) {
                files.save(locked);
            }
            return locked;
        });
        if (file.remoteDeletedAt() == null) {
            destroyQuietly(fileId, who);
        }
    }

    @Override
    public boolean replace(ReplaceCommand c, String caller) {
        if (c == null || c.oldFileId() == null || c.newFileId() == null || c.ownerUserId() == null
                || c.entityType() == null || c.entityType().isBlank() || c.entityId() == null) {
            throw new IllegalArgumentException("oldFileId, newFileId, ownerUserId, entityType, entityId bắt buộc");
        }
        if (c.oldFileId().equals(c.newFileId())) {
            throw new IllegalArgumentException("oldFileId và newFileId trùng nhau");
        }
        String who = service(caller);
        StoredFile deleted = tx.inTransaction(() -> {
            // Khoá theo thứ tự id cố định: hai event chéo nhau không deadlock.
            boolean oldFirst = c.oldFileId().compareTo(c.newFileId()) < 0;
            StoredFile first = lock(oldFirst ? c.oldFileId() : c.newFileId());
            StoredFile second = lock(oldFirst ? c.newFileId() : c.oldFileId());
            StoredFile oldFile = oldFirst ? first : second;
            StoredFile newFile = oldFirst ? second : first;

            if (!newFile.ownerUserId().equals(c.ownerUserId()) || !oldFile.ownerUserId().equals(c.ownerUserId())) {
                throw new OperationNotPermittedException("File không thuộc người dùng này");
            }
            if (!newFile.attachedTo(c.entityType(), c.entityId())) {
                throw new OperationNotPermittedException("File mới chưa gắn vào bản ghi này");
            }
            if (!oldFile.purpose().equals(newFile.purpose())) {
                throw new OperationNotPermittedException("Hai file khác mục đích");
            }
            if (!c.entityType().equals(oldFile.entityType()) || !c.entityId().equals(oldFile.entityId())) {
                throw new OperationNotPermittedException("File cũ không thuộc bản ghi này");
            }
            if (oldFile.status() == FileStatus.DELETED) {
                return null;   // event gửi lại
            }
            oldFile.delete(clock.instant(), who);
            return files.save(oldFile);
        });
        if (deleted == null) {
            return false;
        }
        destroyQuietly(deleted.id(), who);
        return true;
    }

    // ------------------------------------------------------------------ nội bộ

    private void checkQuota(UUID owner, PurposeRule rule, long size, Instant now) {
        Instant dayAgo = now.minus(Duration.ofHours(24));
        if (files.countByStatusSince(owner, FileStatus.REJECTED, dayAgo) >= limits.rejectLockout()) {
            throw new QuotaExceededException("File bị từ chối quá nhiều lần — thử lại sau 24 giờ");
        }
        if (files.countCreatedSince(owner, now.minus(Duration.ofMinutes(1))) >= limits.perMinute()) {
            throw new QuotaExceededException("Tải lên quá nhanh — thử lại sau ít phút");
        }
        if (files.countCreatedSince(owner, dayAgo) >= limits.perDay()) {
            throw new QuotaExceededException("Đã hết lượt tải lên trong ngày");
        }
        if (files.sumDeclaredBytesSince(owner, rule.purpose(), dayAgo) + size > rule.dailyBytes()) {
            throw new QuotaExceededException("Đã vượt dung lượng tải lên trong ngày ("
                    + megabytes(rule.dailyBytes()) + " MB)");
        }
    }

    /** Lý do file thật không hợp lệ, null nếu hợp lệ. */
    private static String violation(PurposeRule rule, RemoteResource remote) {
        if (!rule.resourceType().equals(remote.resourceType())) {
            return "Sai loại file (" + remote.resourceType() + ")";
        }
        if (!rule.allows(remote.format())) {
            return "Định dạng " + remote.format() + " không được nhận";
        }
        if (remote.bytes() > rule.maxBytes()) {
            return "File vượt " + megabytes(rule.maxBytes()) + " MB";
        }
        return null;
    }

    /** File chuyển REJECTED (nếu còn PENDING), xoá object, trả lại exception để ném. */
    private DomainException rejectAndDestroy(UUID fileId, RemoteResource remote, String who, DomainException error) {
        tx.inTransaction(() -> {
            StoredFile locked = lock(fileId);
            if (locked.status() == FileStatus.PENDING) {
                locked.reject(error.getMessage(), remote, clock.instant(), who);
                files.save(locked);
            }
            return null;
        });
        destroyQuietly(fileId, who);
        return error;
    }

    /**
     * Kiểm nội dung thật: chỉ đọc {@link FileSignature#HEAD_BYTES} byte đầu (không tải cả video).
     * Rỗng → {@link EmptyFileException}; chữ ký không nhận ra, không thuộc whitelist purpose, không khớp đuôi file,
     * Content-Type khai báo hoặc định dạng Cloudinary → {@link FileSignatureMismatchException}. Hợp lệ → null.
     */
    private DomainException contentViolation(PurposeRule rule, StoredFile file, RemoteResource remote) {
        if (remote.bytes() <= 0) {
            return new EmptyFileException("File rỗng");
        }
        byte[] head = storage.readHead(file.publicId(), file.resourceType(), remote.format(), FileSignature.HEAD_BYTES);
        if (head == null || head.length == 0) {
            return new EmptyFileException("File rỗng");
        }
        String actual = FileSignature.detect(head).orElse(null);
        if (actual == null || !rule.allows(actual)) {
            return new FileSignatureMismatchException("Nội dung file không phải "
                    + String.join(", ", rule.formats().stream().sorted().toList()));
        }
        String declaredExt = PurposeRule.extensionOf(file.originalFilename());
        if (!actual.equals(declaredExt)) {
            return new FileSignatureMismatchException("Nội dung file là " + actual + " nhưng đuôi file là ." + declaredExt);
        }
        if (!actual.equals(FileSignature.normalize(remote.format()))) {
            return new FileSignatureMismatchException("Nội dung file là " + actual + " nhưng kho lưu trữ nhận là "
                    + remote.format());
        }
        if (!FileSignature.contentTypeMatches(file.contentType(), actual)) {
            return new FileSignatureMismatchException("Nội dung file là " + actual + " nhưng khai báo "
                    + file.contentType());
        }
        return null;
    }

    /** Xoá object; lỗi thì để job dọn thử lại (remote_deleted_at vẫn trống). */
    private void destroyQuietly(UUID fileId, String who) {
        try {
            StoredFile file = get(fileId);
            storage.destroy(file.publicId(), file.resourceType());
            tx.inTransaction(() -> {
                StoredFile locked = lock(fileId);
                locked.markRemoteDeleted(clock.instant(), who);
                return files.save(locked);
            });
        } catch (RuntimeException e) {
            log.log(System.Logger.Level.WARNING, "Chưa xoá được object của file " + fileId + ", job dọn sẽ thử lại: "
                    + e.getMessage());
        }
    }

    private StoredFile owned(Actor actor, UUID fileId) {
        return files.findById(fileId)
                .filter(f -> f.ownerUserId().equals(actor.userId()))
                .orElseThrow(FileNotFoundException::new);
    }

    private StoredFile lock(UUID fileId) {
        return files.findByIdForUpdate(fileId).orElseThrow(FileNotFoundException::new);
    }

    private PurposeRule rule(String purpose) {
        return Optional.ofNullable(purpose).map(rules::get)
                .orElseThrow(() -> new IllegalArgumentException("purpose không hợp lệ: " + purpose));
    }

    private void requireStorage() {
        if (!storage.configured()) {
            throw new StorageUnavailableException("Kho lưu trữ chưa được cấu hình");
        }
    }

    private static String cleanFilename(String filename) {
        String name = Objects.requireNonNullElse(filename, "file");
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = name.replaceAll("\\p{Cntrl}", "").trim();
        if (name.isEmpty()) {
            name = "file";
        }
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }

    private static String cleanContentType(String contentType) {
        if (contentType == null || !contentType.matches("^[\\w.+-]{1,50}/[\\w.+-]{1,50}$")) {
            return null;
        }
        return contentType;
    }

    private static long megabytes(long bytes) {
        return bytes / (1024 * 1024);
    }

    static String user(UUID userId) {
        return "user:" + userId;
    }

    static String service(String caller) {
        return "service:" + (caller != null && caller.matches("^[a-z0-9-]{1,50}$") ? caller : "unknown");
    }
}
