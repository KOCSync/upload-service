package com.influencer.upload.core.domain.model;

/**
 * Vòng đời file:
 * <pre>
 * PENDING ──complete (hợp lệ)──▶ READY ──attach──▶ ATTACHED ──delete──▶ DELETED
 *    │                              │
 *    ├─complete (sai)──▶ REJECTED    └─quá hạn chưa gắn──▶ EXPIRED
 *    └─quá hạn / xin file mới cùng ngữ cảnh──▶ EXPIRED
 * </pre>
 * REJECTED / EXPIRED / DELETED là trạng thái cuối; job dọn xoá object trên Cloudinary
 * rồi ghi {@code remote_deleted_at}.
 */
public enum FileStatus {
    PENDING,
    READY,
    ATTACHED,
    REJECTED,
    EXPIRED,
    DELETED;

    public boolean unattached() {
        return this == PENDING || this == READY;
    }

    public boolean terminal() {
        return this == REJECTED || this == EXPIRED || this == DELETED;
    }
}
