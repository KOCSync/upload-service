package com.influencer.upload.api.security;

import com.influencer.upload.core.application.port.in.Actor;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Locale;
import java.util.UUID;

/** Đổi JWT identity-service → Actor (sub, role). */
public final class CurrentActor {

    private CurrentActor() {
    }

    public static Actor from(Jwt jwt) {
        String role = jwt.getClaimAsString("role");
        return new Actor(UUID.fromString(jwt.getSubject()), role == null ? null : role.toLowerCase(Locale.ROOT));
    }
}
