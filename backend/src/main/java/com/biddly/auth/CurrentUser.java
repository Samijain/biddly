package com.biddly.auth;

import org.springframework.security.oauth2.jwt.Jwt;

/** Who is calling: the {@code sub} claim of the verified access token is the user's id. Never trust an id from the body. */
public final class CurrentUser {

    private CurrentUser() {
    }

    public static Long id(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
