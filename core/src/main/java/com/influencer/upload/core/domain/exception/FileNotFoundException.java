package com.influencer.upload.core.domain.exception;

/** Không có file, hoặc file không thuộc người gọi (không lộ là file tồn tại). */
public class FileNotFoundException extends DomainException {
    public FileNotFoundException() {
        super("Không tìm thấy file");
    }
}
