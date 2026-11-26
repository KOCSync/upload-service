package com.influencer.upload.core.domain.exception;

/** File đã lên Cloudinary nhưng sai dung lượng / định dạng: đã xoá, file chuyển REJECTED. */
public class UploadRejectedException extends DomainException {
    public UploadRejectedException(String message) {
        super(message);
    }
}
