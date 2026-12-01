package com.biddly.auth;

/**
 * Who Google says the user is, taken from an ID token that {@link GoogleTokenVerifier} has fully checked.
 *
 * @param subject Google's account ID (the {@code sub} claim). It never changes, so it identifies the account.
 * @param email   the Google account's email, already known to be verified
 * @param name    the display name to use for a new account
 */
public record GoogleIdentity(String subject, String email, String name) {
}
