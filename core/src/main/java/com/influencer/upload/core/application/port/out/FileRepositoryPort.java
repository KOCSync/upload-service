package com.influencer.upload.core.application.port.out;

import com.influencer.upload.core.domain.model.FileStatus;
import com.influencer.upload.core.domain.model.StoredFile;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FileRepositoryPort {

    StoredFile save(StoredFile file);

    Optional<StoredFile> findById(UUID id);

    /** Khoá dòng (SELECT ... FOR UPDATE) — chống attach / complete chạy song song. */
    Optional<StoredFile> findByIdForUpdate(UUID id);

    long countCreatedSince(UUID ownerUserId, Instant since);

    long sumDeclaredBytesSince(UUID ownerUserId, String purpose, Instant since);

    long countByStatusSince(UUID ownerUserId, FileStatus status, Instant since);

    long countUnattached(UUID ownerUserId);

    /** File PENDING / READY của người gọi theo ngữ cảnh; campaignId / taskId null = khớp null. */
    List<StoredFile> findUnattached(UUID ownerUserId, String purpose, UUID campaignId, UUID taskId);

    List<StoredFile> findPendingExpiredBefore(Instant now, int limit);

    List<StoredFile> findReadyBefore(Instant readyBefore, int limit);

    /** File ở trạng thái cuối chưa xoá object trên Cloudinary. */
    List<StoredFile> findAwaitingRemoteDelete(int limit);
}
