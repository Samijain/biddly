package com.biddly.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.biddly.TestcontainersConfiguration;
import com.biddly.auction.AuctionRepository;
import com.biddly.bid.BidRepository;
import com.biddly.user.Role;
import com.biddly.user.User;
import com.biddly.user.UserRepository;
import com.biddly.user.UserStatus;

/** POST /api/v1/auth/google (US-32, R30, R31), with tokens signed by a test key instead of Google's. */
@Import({ TestcontainersConfiguration.class, GoogleTestTokens.Config.class })
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GoogleSignInIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    AuctionRepository auctionRepository;

    @Autowired
    BidRepository bidRepository;

    @Autowired
    RefreshTokenRepository refreshTokenRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        bidRepository.deleteAll();
        auctionRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    /** Passes already: @Valid refuses the body before the service runs. */
    @Test
    void aMissingTokenIsABadRequest() {
        var result = mvc.post().uri("/api/v1/auth/google").contentType(MediaType.APPLICATION_JSON).content("""
                {"idToken": "  "}""").exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    /** Passes already: a Google-only account has no password, and your 11b login gives it the usual vague 401 (R28). */
    @Test
    void aGoogleOnlyAccountCannotSignInWithAPassword() {
        userRepository.save(User.fromGoogle("Priya Shah", "priya.shah@gmail.com", "google-priya-0001"));

        var result = mvc.post().uri("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                {"email": "priya.shah@gmail.com", "password": "anything-at-all"}""").exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_CREDENTIALS");
    }

    @Nested
    class Challenge11d {

        @Test
        void theFirstGoogleSignInCreatesAnAccountWithoutAPassword() {
            var result = google(GoogleTestTokens.token("google-priya-0001", "Priya.Shah@Gmail.com", "  Priya Shah "));

            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.account.email").isEqualTo("priya.shah@gmail.com");
            assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE)).contains(AuthController.REFRESH_COOKIE, "HttpOnly");

            var priya = userRepository.findByGoogleSubject("google-priya-0001").orElseThrow();
            assertThat(priya.getDisplayName()).isEqualTo("Priya Shah");
            assertThat(priya.getEmail()).isEqualTo("priya.shah@gmail.com");
            assertThat(priya.getPasswordHash()).isNull();
            assertThat(priya.getRole()).isEqualTo(Role.USER);
        }

        @Test
        void theAccessTokenWorksLikeOneFromAPasswordSignIn() {
            var accessToken = accessTokenOf(google(GoogleTestTokens.token(claims -> { })));

            var me = mvc.get().uri("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken).exchange();

            assertThat(me).hasStatusOk().bodyJson().extractingPath("$.email").isEqualTo("priya.shah@gmail.com");
        }

        /** Found by Google's ID, which never changes; the email does not matter once the account exists. */
        @Test
        void theSameGoogleAccountSignsInToTheSameBiddlyAccountEvenAfterItsEmailChanged() {
            google(GoogleTestTokens.token("google-priya-0001", "priya.shah@gmail.com", "Priya Shah"));

            var later = google(GoogleTestTokens.token("google-priya-0001", "priya.new@gmail.com", "Priya Shah"));

            assertThat(later).hasStatusOk();
            assertThat(userRepository.count()).isEqualTo(1);
            assertThat(later).bodyJson().extractingPath("$.account.email").isEqualTo("priya.shah@gmail.com");
        }

        /** R31: whoever holds a Google account for this email must not take over the password account. */
        @Test
        void anEmailThatAlreadyHasAPasswordAccountIsRefusedAndNotLinked() {
            userRepository.save(new User("Priya Shah", "priya.shah@gmail.com", passwordEncoder.encode("correct-horse-42")));

            var result = google(GoogleTestTokens.token("google-priya-0001", "PRIYA.SHAH@gmail.com", "Priya Shah"));

            assertThat(result).hasStatus(HttpStatus.CONFLICT);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("ACCOUNT_EXISTS");
            assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE)).isNull();
            assertThat(userRepository.findByGoogleSubject("google-priya-0001")).isEmpty();
            assertThat(userRepository.count()).isEqualTo(1);
            assertThat(refreshTokenRepository.count()).isZero();
        }

        @Test
        void aSuspendedGoogleAccountCannotSignIn() {
            var priya = userRepository.save(User.fromGoogle("Priya Shah", "priya.shah@gmail.com", "google-priya-0001"));
            ReflectionTestUtils.setField(priya, "status", UserStatus.SUSPENDED);
            userRepository.save(priya);

            var result = google(GoogleTestTokens.token(claims -> { }));

            assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("ACCOUNT_SUSPENDED");
            assertThat(refreshTokenRepository.count()).isZero();
        }

        @Test
        void aBadTokenIsRefusedAndCreatesNothing() {
            var result = google(GoogleTestTokens.signedByAnotherKey());

            assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_GOOGLE_TOKEN");
            assertThat(userRepository.count()).isZero();
        }
    }

    private MvcTestResult google(String idToken) {
        return mvc.post().uri("/api/v1/auth/google").contentType(MediaType.APPLICATION_JSON)
                .content("{\"idToken\": \"%s\"}".formatted(idToken)).exchange();
    }

    private static String accessTokenOf(MvcTestResult result) {
        var json = new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        var matcher = Pattern.compile("\"accessToken\":\"([^\"]+)\"").matcher(json);
        assertThat(matcher.find()).as("an access token in the body").isTrue();
        return matcher.group(1);
    }
}
