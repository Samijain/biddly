package com.biddly.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.biddly.common.UnauthorizedException;

/** R30, with tokens signed by a test key pair. Every refusal must be the same 401. */
class GoogleTokenVerifierTest {

    private final GoogleTokenVerifier verifier = GoogleTestTokens.verifier();

    @Test
    void acceptsAValidTokenAndReturnsWhoItIs() {
        var identity = verifier.verify(GoogleTestTokens.token(claims -> { }));

        assertThat(identity).isEqualTo(new GoogleIdentity("google-priya-0001", "priya.shah@gmail.com", "Priya Shah"));
    }

    @Test
    void acceptsTheIssuerWithoutHttpsToo() {
        var identity = verifier.verify(GoogleTestTokens.token(claims -> claims.issuer("accounts.google.com")));

        assertThat(identity.subject()).isEqualTo("google-priya-0001");
    }

    @Test
    void acceptsAnAudienceListThatIncludesUs() {
        var token = GoogleTestTokens.token(claims -> claims.audience(List.of("some-other-app", GoogleTestTokens.CLIENT_ID)));

        assertThat(verifier.verify(token).email()).isEqualTo("priya.shah@gmail.com");
    }

    @Test
    void usesTheStartOfTheEmailWhenThereIsNoName() {
        var token = GoogleTestTokens.token(claims -> claims.claims(all -> all.remove("name")));

        assertThat(verifier.verify(token).name()).isEqualTo("priya.shah");
    }

    @Test
    void refusesATokenForAnotherApp() {
        assertRefused(GoogleTestTokens.token(claims -> claims.audience(List.of("someone-elses-app.apps.googleusercontent.com"))));
    }

    @Test
    void refusesATokenNotIssuedByGoogle() {
        assertRefused(GoogleTestTokens.token(claims -> claims.issuer("https://evil.example.com")));
    }

    @Test
    void refusesAnExpiredToken() {
        var lastWeek = Instant.now().minus(7, ChronoUnit.DAYS);
        assertRefused(GoogleTestTokens.token(claims -> claims.issuedAt(lastWeek).expiresAt(lastWeek.plus(1, ChronoUnit.HOURS))));
    }

    @Test
    void refusesATokenSignedWithAnotherKey() {
        assertRefused(GoogleTestTokens.signedByAnotherKey());
    }

    @Test
    void refusesAnUnverifiedEmail() {
        assertRefused(GoogleTestTokens.token(claims -> claims.claim("email_verified", false)));
    }

    @Test
    void treatsAMissingEmailVerifiedAsUnverified() {
        assertRefused(GoogleTestTokens.token(claims -> claims.claims(all -> all.remove("email_verified"))));
    }

    @ParameterizedTest
    @ValueSource(strings = { "not-a-jwt", "a.b.c", "eyJhbGciOiJub25lIn0.eyJzdWIiOiJ4In0." })
    void refusesThingsThatAreNotGoogleTokensAtAll(String garbage) {
        assertRefused(garbage);
    }

    private void assertRefused(String token) {
        assertThatThrownBy(() -> verifier.verify(token))
                .isInstanceOf(UnauthorizedException.class)
                .extracting("code").isEqualTo("INVALID_GOOGLE_TOKEN");
    }
}
