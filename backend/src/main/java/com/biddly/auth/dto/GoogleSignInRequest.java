package com.biddly.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** Body of POST /api/v1/auth/google: the ID token Google's button gave the browser. */
public record GoogleSignInRequest(@NotBlank String idToken) {

    /** The token is a credential, so it never goes into a log line. */
    @Override
    public String toString() {
        return "GoogleSignInRequest[idToken=***]";
    }
}
