package com.influencer.upload.api.web.dto;

import com.influencer.upload.core.application.port.in.SignedUrl;

import java.time.Instant;

public record SignedUrlResponse(String url, Instant expiresAt) {

    public static SignedUrlResponse of(SignedUrl s) {
        return new SignedUrlResponse(s.url(), s.expiresAt());
    }
}
