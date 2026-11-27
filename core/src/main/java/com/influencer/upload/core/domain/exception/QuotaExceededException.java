package com.influencer.upload.core.domain.exception;

/** Vượt rate limit / quota upload (HTTP 429). */
public class QuotaExceededException extends DomainException {
    public QuotaExceededException(String message) {
        super(message);
    }
}
