package com.influencer.upload.core.domain.exception;

/** Thao tác không hợp với trạng thái hiện tại (vd attach file chưa complete). */
public class InvalidFileStateException extends DomainException {
    public InvalidFileStateException(String message) {
        super(message);
    }
}
