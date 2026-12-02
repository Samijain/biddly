package com.biddly.configuration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import com.biddly.auth.GoogleTokenVerifier;

/**
 * Google's ID tokens are RS256: Google signs with a private key and publishes the public keys at its JWKS URL.
 * Nimbus downloads them on the first Google sign-in, caches them, and fetches again when Google rotates its keys.
 *
 * The decoder is deliberately not a JwtDecoder bean: SecurityConfig's resource server uses the only JwtDecoder bean
 * for Biddly's own access tokens, and Google tokens must never be accepted as those.
 */
@Configuration(proxyBeanMethods = false)
public class GoogleConfig {

    static final String GOOGLE_JWKS_URL = "https://www.googleapis.com/oauth2/v3/certs";

    private static final Logger log = LoggerFactory.getLogger(GoogleConfig.class);

    @Bean
    GoogleTokenVerifier googleTokenVerifier(@Value("${biddly.auth.google.client-id}") String clientId) {
        if (clientId.isBlank()) {
            log.warn("GOOGLE_CLIENT_ID is not set, so every Google sign-in will be refused. "
                    + "Set it in the terminal or in backend/.env.local.");
        }
        var decoder = NimbusJwtDecoder.withJwkSetUri(GOOGLE_JWKS_URL).jwsAlgorithm(SignatureAlgorithm.RS256).build();
        return new GoogleTokenVerifier(decoder, clientId);
    }
}
