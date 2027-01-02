package com.influencer.upload.core.domain.exception;

/** File đã lên kho lưu trữ nhưng rỗng (0 byte): đã xoá, file chuyển REJECTED. */
public class EmptyFileException extends DomainException {
    public EmptyFileException(String message) {
        super(message);
    }
}
