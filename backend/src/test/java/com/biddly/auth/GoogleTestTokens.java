package com.biddly.auth;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.function.Consumer;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;

/**
 * Fake Google ID tokens for tests, signed with a test RSA key pair instead of Google's. The verifier under test
 * trusts this key's public half, exactly as the real one trusts Google's published keys. No network involved.
 */
public final class GoogleTestTokens {

    public static final String CLIENT_ID = "biddly-test.apps.googleusercontent.com";

    private static final KeyPair GOOGLE_KEYS = newKeyPair();
    private static final KeyPair ATTACKER_KEYS = newKeyPair();

    private GoogleTestTokens() {
    }

    /** What the real GoogleConfig builds, but trusting the test key. */
    public static GoogleTokenVerifier verifier() {
        return new GoogleTokenVerifier(NimbusJwtDecoder.withPublicKey((RSAPublicKey) GOOGLE_KEYS.getPublic()).build(), CLIENT_ID);
    }

    /** A valid token for Priya; {@code changes} can override any claim. */
    public static String token(Consumer<JwtClaimsSet.Builder> changes) {
        return sign(GOOGLE_KEYS, changes);
    }

    public static String token(String subject, String email, String name) {
        return token(claims -> claims.subject(subject).claim("email", email).claim("name", name));
    }

    /** Every claim is right, but the signature is from a key Google never had. */
    public static String signedByAnotherKey() {
        return sign(ATTACKER_KEYS, claims -> { });
    }

    private static String sign(KeyPair keys, Consumer<JwtClaimsSet.Builder> changes) {
        var now = Instant.now();
        var claims = JwtClaimsSet.builder()
                .issuer("https://accounts.google.com")
                .audience(List.of(CLIENT_ID))
                .subject("google-priya-0001")
                .issuedAt(now)
                .expiresAt(now.plus(1, ChronoUnit.HOURS))
                .claim("email", "priya.shah@gmail.com")
                .claim("email_verified", true)
                .claim("name", "Priya Shah");
        changes.accept(claims);
        return encoder(keys).encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claims.build()))
                .getTokenValue();
    }

    private static JwtEncoder encoder(KeyPair keys) {
        var jwk = new RSAKey.Builder((RSAPublicKey) keys.getPublic()).privateKey((RSAPrivateKey) keys.getPrivate()).build();
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(jwk)));
    }

    private static KeyPair newKeyPair() {
        try {
            var generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** For @SpringBootTest: replaces the real verifier, which would fetch Google's keys, with the test one. */
    @TestConfiguration(proxyBeanMethods = false)
    public static class Config {
        @Bean
        @Primary
        GoogleTokenVerifier testGoogleTokenVerifier() {
            return verifier();
        }
    }
}
