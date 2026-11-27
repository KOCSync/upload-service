package com.influencer.upload.core.application.port.in;

import java.time.Instant;

public record SignedUrl(String url, Instant expiresAt) {
}
