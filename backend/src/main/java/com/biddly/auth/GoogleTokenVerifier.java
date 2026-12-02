package com.biddly.auth;

import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import com.biddly.common.UnauthorizedException;


/**
 * Checks a Google ID token (R30). Google signs it with RS256 and its private key; we check it with Google's public
 * keys. Unlike our own HS256 tokens, we can verify Google's tokens but never create them.
 *
 * Built in {@code configuration/GoogleConfig}. Tests build one with a test key pair instead (GoogleTestTokens).
 */
public class GoogleTokenVerifier {

    /** Google uses both forms. */
    static final Set<String> ISSUERS = Set.of("https://accounts.google.com", "accounts.google.com");

    /** The browser always gets the same vague 401; the log says which check failed. Never log the token itself. */
    private static final Logger log = LoggerFactory.getLogger(GoogleTokenVerifier.class);

    private final JwtDecoder decoder;
    private final String clientId;

    /**
     * @param decoder  already checks the RS256 signature against Google's public keys, and the expiry
     *                 ({@code exp}, with 60 s of clock skew). It throws a {@code JwtException} when either fails.
     * @param clientId our OAuth client ID: a token for any other app must be refused
     */
    public GoogleTokenVerifier(JwtDecoder decoder, String clientId) {
        this.decoder = decoder;
        this.clientId = clientId;
    }

    /**
     * CHALLENGE 11d: turn a Google ID token into a {@link GoogleIdentity}, or refuse it.
     *
     * <ul>
     *   <li>{@code decoder.decode(idToken)} checks the signature and the expiry. Anything it rejects (a bad signature,
     *       an expired token, not a JWT at all) throws {@code JwtException}.</li>
     *   <li>The issuer ({@code iss}) must be one of {@link #ISSUERS}.</li>
     *   <li>The audience ({@code aud}) must contain our {@code clientId}. A real Google token issued to another
     *       website must not sign anyone in here.</li>
     *   <li>{@code email_verified} must be {@code true}. Missing counts as not verified.</li>
     *   <li>Every refusal is the same 401: {@code UnauthorizedException("INVALID_GOOGLE_TOKEN",
     *       "Google sign-in failed. Please try again.")}. Never a 500, whatever the caller sends.</li>
     *   <li>Return {@code sub}, {@code email} and {@code name}. If the token has no {@code name}, use the part of the
     *       email before the {@code @}.</li>
     * </ul>
     */
    public GoogleIdentity verify(String idToken) {
        Jwt jwt;
        try{
            jwt = decoder.decode(idToken);
        }catch(JwtException ex){
            log.warn("Google token refused: {}", ex.getMessage());
            throw invalidGoogleToken();
        }
        String name = jwt.getClaimAsString("name");
        String email = jwt.getClaimAsString("email");
        String refusal = !ISSUERS.contains(jwt.getClaimAsString("iss")) ? "issuer " + jwt.getClaimAsString("iss")
                : !jwt.getAudience().contains(clientId) ? "audience " + jwt.getAudience() + " is not our client ID '" + clientId + "'"
                : !Boolean.parseBoolean(jwt.getClaimAsString("email_verified")) ? "email not verified"
                : null;
        if (refusal != null) {
            log.warn("Google token refused: {}", refusal);
            throw invalidGoogleToken();
        }
        return new GoogleIdentity(jwt.getClaimAsString("sub"), email, name != null ? name : email.substring(0, email.indexOf('@')));
    }

    static UnauthorizedException invalidGoogleToken() {
        return new UnauthorizedException("INVALID_GOOGLE_TOKEN", "Google sign-in failed. Please try again.");
    }
}
