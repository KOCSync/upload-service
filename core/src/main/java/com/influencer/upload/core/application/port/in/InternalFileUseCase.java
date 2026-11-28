package com.influencer.upload.core.application.port.in;

import com.influencer.upload.core.domain.model.StoredFile;

import java.time.Duration;
import java.util.UUID;

/** API nội bộ cho content-service / business-service (X-Internal-Secret). */
public interface InternalFileUseCase {

    StoredFile attach(UUID fileId, AttachCommand command, String caller);

    StoredFile get(UUID fileId);

    /** Link tải có hạn. Service nghiệp vụ tự kiểm quyền người xem trước khi gọi. */
    SignedUrl signedUrl(UUID fileId, Duration ttl, boolean attachment);

    void delete(UUID fileId, String caller);

    /**
     * Xoá file cũ sau khi bản ghi nghiệp vụ đã chuyển sang file mới.
     *
     * @return true nếu lần này xoá file cũ; false nếu file cũ đã xoá từ trước (event gửi lại)
     * Ném IllegalArgumentException khi thiếu trường / hai id trùng; OperationNotPermittedException khi hai file
     * không khớp chủ / entity / purpose hoặc file mới chưa gắn; FileNotFoundException khi không có file.
     */
    boolean replace(ReplaceCommand command, String caller);
}
