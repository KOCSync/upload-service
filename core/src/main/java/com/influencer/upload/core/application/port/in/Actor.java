package com.influencer.upload.core.application.port.in;

import java.util.UUID;

/**
 * Người gọi API công khai (từ JWT identity-service).
 *
 * @param userId claim {@code sub}
 * @param role   claim {@code role} chữ thường (koc, business, admin...)
 */
public record Actor(UUID userId, String role) {
}
