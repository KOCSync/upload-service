package com.influencer.upload.core.application.service;

import com.influencer.upload.core.application.port.in.FileMaintenanceUseCase;
import com.influencer.upload.core.application.port.out.FileRepositoryPort;
import com.influencer.upload.core.application.port.out.MediaStoragePort;
import com.influencer.upload.core.application.port.out.TransactionRunner;
import com.influencer.upload.core.domain.model.FileStatus;
import com.influencer.upload.core.domain.model.StoredFile;

import java.time.Clock;
import java.time.Instant;
import java.util.OptionalDouble;
import java.util.UUID;

/**
 * Dọn file:
 * <ol>
 *   <li>PENDING quá {@code expires_at} → EXPIRED</li>
 *   <li>READY chưa gắn quá {@code readyTtl} → EXPIRED (file mồ côi)</li>
 *   <li>REJECTED / EXPIRED / DELETED chưa xoá object → gọi Cloudinary destroy, ghi remote_deleted_at</li>
 * </ol>
 * và đọc mức dùng gói Cloudinary cho cầu dao {@link UsageGuard}.
 */
public class FileMaintenanceService implements FileMaintenanceUseCase {

    private static final String SYSTEM = "system:cleanup";
    private static final System.Logger log = System.getLogger(FileMaintenanceService.class.getName());

    private final FileRepositoryPort files;
    private final MediaStoragePort storage;
    private final TransactionRunner tx;
    private final Clock clock;
    private final UploadLimits limits;
    private final UsageGuard usageGuard;

    public FileMaintenanceService(FileRepositoryPort files, MediaStoragePort storage, TransactionRunner tx,
                                  Clock clock, UploadLimits limits, UsageGuard usageGuard) {
        this.files = files;
        this.storage = storage;
        this.tx = tx;
        this.clock = clock;
        this.limits = limits;
        this.usageGuard = usageGuard;
    }

    @Override
    public int cleanup() {
        Instant now = clock.instant();
        int done = 0;
        for (StoredFile f : files.findPendingExpiredBefore(now, limits.cleanupBatch())) {
            done += expireIf(f.id(), FileStatus.PENDING);
        }
        for (StoredFile f : files.findReadyBefore(now.minus(limits.readyTtl()), limits.cleanupBatch())) {
            done += expireIf(f.id(), FileStatus.READY);
        }
        if (!storage.configured()) {
            return done;
        }
        for (StoredFile f : files.findAwaitingRemoteDelete(limits.cleanupBatch())) {
            try {
                storage.destroy(f.publicId(), f.resourceType(), f.deliveryType());
                tx.inTransaction(() -> {
                    StoredFile locked = files.findByIdForUpdate(f.id()).orElseThrow();
                    locked.markRemoteDeleted(clock.instant(), SYSTEM);
                    return files.save(locked);
                });
                done++;
            } catch (RuntimeException e) {
                // Cloudinary lỗi: dừng lượt này, lượt sau thử lại
                log.log(System.Logger.Level.WARNING, "Dọn file " + f.id() + " lỗi: " + e.getMessage());
                break;
            }
        }
        return done;
    }

    @Override
    public void refreshUsage() {
        if (!storage.configured()) {
            return;
        }
        OptionalDouble percent = storage.usagePercent();
        usageGuard.update(percent);
        if (percent.isPresent() && percent.getAsDouble() >= limits.usageWarnPercent()) {
            log.log(System.Logger.Level.WARNING, String.format(
                    "Cloudinary đã dùng %.1f%% hạn mức gói (cảnh báo từ %.0f%%, ngừng nhận file từ %.0f%%)",
                    percent.getAsDouble(), limits.usageWarnPercent(), limits.usageBlockPercent()));
        }
    }

    private int expireIf(UUID id, FileStatus expected) {
        return tx.inTransaction(() -> {
            StoredFile locked = files.findByIdForUpdate(id).orElse(null);
            if (locked == null || locked.status() != expected) {
                return 0;
            }
            locked.expire(clock.instant(), SYSTEM);
            files.save(locked);
            return 1;
        });
    }
}
