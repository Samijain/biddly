package com.biddly.auth;

import java.time.Instant;

import com.biddly.user.User;

/** Test helper: a real, signed access token for a saved user, ready for the Authorization header. */
public final class AccessTokens {

    private AccessTokens() {
    }

    public static String bearer(JwtService jwtService, User user) {
        return "Bearer " + jwtService.createAccessToken(user, Instant.now()).value();
    }
}
