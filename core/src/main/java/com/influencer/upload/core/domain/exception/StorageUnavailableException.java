package com.influencer.upload.core.domain.exception;

/** Cloudinary chưa cấu hình, lỗi, hoặc cầu dao dung lượng đang ngắt (HTTP 503). */
public class StorageUnavailableException extends DomainException {
    public StorageUnavailableException(String message) {
        super(message);
    }

    public StorageUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
