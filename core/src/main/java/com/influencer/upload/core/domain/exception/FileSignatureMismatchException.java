package com.influencer.upload.core.domain.exception;

/**
 * Chữ ký đầu file (magic bytes) không khớp đuôi file / Content-Type khai báo / định dạng Cloudinary,
 * hoặc không thuộc loại được nhận: đã xoá, file chuyển REJECTED.
 */
public class FileSignatureMismatchException extends DomainException {
    public FileSignatureMismatchException(String message) {
        super(message);
    }
}
