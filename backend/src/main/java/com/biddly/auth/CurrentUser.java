package com.biddly.auth;

import org.springframework.security.oauth2.jwt.Jwt;

import com.biddly.user.Role;

/** Who is calling: the {@code sub} claim of the verified access token is the user's id. Never trust an id from the body. */
public final class CurrentUser {

    private CurrentUser() {
    }

    public static Long id(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }

    /** From the signed {@code role} claim (JwtService), so as fresh as the token: at most 15 minutes old. */
    public static boolean isAdmin(Jwt jwt) {
        return Role.ADMIN.name().equals(jwt.getClaimAsString("role"));
    }
}
