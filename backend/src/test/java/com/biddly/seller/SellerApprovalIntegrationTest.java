package com.biddly.seller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.biddly.TestcontainersConfiguration;
import com.biddly.auction.AuctionRepository;
import com.biddly.auth.AccessTokens;
import com.biddly.auth.JwtService;
import com.biddly.auth.RefreshTokenRepository;
import com.biddly.bid.BidRepository;
import com.biddly.user.SellerStatus;
import com.biddly.user.TestUsers;
import com.biddly.user.User;
import com.biddly.user.UserRepository;

/** Seller approval over HTTP (R32, US-33, US-43), against a real PostgreSQL. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SellerApprovalIntegrationTest {

    private static final String QUEUE = "/api/v1/admin/seller-requests";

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
    JwtService jwtService;

    private User admin;
    private User rohan;

    @BeforeEach
    void setUp() {
        bidRepository.deleteAll();
        auctionRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
        admin = userRepository.save(TestUsers.admin("Ada Admin", "ada@test.dev"));
        rohan = userRepository.save(new User("Rohan", "rohan@test.dev"));
    }

    // --- Ready already: the URL rule, the queue and the role claim. ---

    @Test
    void theQueueIsForAdminsOnly() {
        assertThat(mvc.get().uri(QUEUE)).hasStatus(HttpStatus.UNAUTHORIZED);

        var asUser = mvc.get().uri(QUEUE).header(HttpHeaders.AUTHORIZATION, AccessTokens.bearer(jwtService, rohan)).exchange();
        assertThat(asUser).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(asUser).bodyJson().extractingPath("$.code").isEqualTo("FORBIDDEN");

        assertThat(mvc.get().uri(QUEUE).header(HttpHeaders.AUTHORIZATION, AccessTokens.bearer(jwtService, admin))).hasStatusOk();
    }

    /** The URL rule refuses before the service runs, so this holds even though approve is still a stub. */
    @Test
    void aUserCannotApproveAnyone() {
        assertThat(mvc.post().uri(QUEUE + "/{id}/approve", rohan.getId())
                .header(HttpHeaders.AUTHORIZATION, AccessTokens.bearer(jwtService, rohan)))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void theQueueShowsPendingRequestsOldestFirst() {
        var now = Instant.now();
        var newer = pending("Newer", "newer@test.dev", now.minus(1, ChronoUnit.HOURS));
        var older = pending("Older", "older@test.dev", now.minus(2, ChronoUnit.DAYS));
        userRepository.save(TestUsers.approvedSeller("Already selling", "seller@test.dev"));

        var result = mvc.get().uri(QUEUE).header(HttpHeaders.AUTHORIZATION, AccessTokens.bearer(jwtService, admin)).exchange();

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$[*].userId").asArray()
                .containsExactly(older.getId().intValue(), newer.getId().intValue());
        assertThat(result).bodyJson().extractingPath("$[0].sellerStatus").isEqualTo("PENDING");
    }

    /** The role is read from the access token, so a promotion needs a new token (after a refresh, within 15 minutes). */
    @Test
    void aNewAdminNeedsANewToken() {
        var oldToken = AccessTokens.bearer(jwtService, rohan);
        rohan.makeAdmin();
        userRepository.save(rohan);

        assertThat(mvc.get().uri(QUEUE).header(HttpHeaders.AUTHORIZATION, oldToken)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(mvc.get().uri(QUEUE).header(HttpHeaders.AUTHORIZATION, AccessTokens.bearer(jwtService, rohan))).hasStatusOk();
    }

    @Test
    void askingNeedsSignIn() {
        assertThat(mvc.post().uri("/api/v1/me/seller-request")).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Nested
    class Challenge11e {

        @Test
        void aUserCanAskToBecomeASeller() {
            var result = requestAccess(rohan);

            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.sellerStatus").isEqualTo("PENDING");
            assertThat(result).bodyJson().extractingPath("$.requestedAt").isNotNull();
            assertThat(userRepository.findById(rohan.getId()).orElseThrow().getSellerStatus()).isEqualTo(SellerStatus.PENDING);
            assertThat(mvc.get().uri(QUEUE).header(HttpHeaders.AUTHORIZATION, AccessTokens.bearer(jwtService, admin)))
                    .bodyJson().extractingPath("$[0].userId").isEqualTo(rohan.getId().intValue());
        }

        @Test
        void askingTwiceIsRefused() {
            requestAccess(rohan);

            var again = requestAccess(rohan);

            assertThat(again).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
            assertThat(again).bodyJson().extractingPath("$.code").isEqualTo("SELLER_REQUEST_ALREADY_PENDING");
        }

        @Test
        void anAdminSellsWithoutAsking() {
            assertThat(createAuction(admin)).hasStatus(HttpStatus.CREATED);
            assertThat(mvc.get().uri(QUEUE).header(HttpHeaders.AUTHORIZATION, AccessTokens.bearer(jwtService, admin)))
                    .bodyJson().extractingPath("$.length()").isEqualTo(0);
        }

        @Test
        void withoutApprovalCreatingAnAuctionIsForbidden() {
            var result = createAuction(rohan);

            assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("SELLER_NOT_APPROVED");
            assertThat(auctionRepository.count()).isZero();
        }

        @Test
        void anApprovedSellerCanCreateAuctions() {
            requestAccess(rohan);

            var approved = decide(rohan, "approve");

            assertThat(approved).hasStatusOk();
            assertThat(approved).bodyJson().extractingPath("$.sellerStatus").isEqualTo("APPROVED");
            assertThat(createAuction(rohan)).hasStatus(HttpStatus.CREATED);
            assertThat(mvc.get().uri("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, AccessTokens.bearer(jwtService, rohan)))
                    .bodyJson().extractingPath("$.sellerStatus").isEqualTo("APPROVED");
        }

        @Test
        void aRejectedUserStillCannotSellButCanAskAgain() {
            requestAccess(rohan);

            assertThat(decide(rohan, "reject")).bodyJson().extractingPath("$.sellerStatus").isEqualTo("REJECTED");
            assertThat(createAuction(rohan)).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(requestAccess(rohan)).bodyJson().extractingPath("$.sellerStatus").isEqualTo("PENDING");
        }

        @Test
        void onlyAPendingRequestCanBeDecided() {
            var result = decide(rohan, "approve");

            assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("SELLER_REQUEST_NOT_PENDING");
            assertThat(userRepository.findById(rohan.getId()).orElseThrow().getSellerStatus()).isEqualTo(SellerStatus.NONE);
        }

        @Test
        void decidingAboutAnUnknownUserIsNotFound() {
            assertThat(mvc.post().uri(QUEUE + "/{id}/approve", 999_999)
                    .header(HttpHeaders.AUTHORIZATION, AccessTokens.bearer(jwtService, admin)))
                    .hasStatus(HttpStatus.NOT_FOUND);
        }
    }

    private User pending(String name, String email, Instant requestedAt) {
        var user = TestUsers.withSellerStatus(new User(name, email), SellerStatus.PENDING);
        return userRepository.save(TestUsers.withSellerRequestedAt(user, requestedAt));
    }

    private MvcTestResult requestAccess(User user) {
        return mvc.post().uri("/api/v1/me/seller-request").header(HttpHeaders.AUTHORIZATION, AccessTokens.bearer(jwtService, user)).exchange();
    }

    private MvcTestResult decide(User user, String decision) {
        return mvc.post().uri(QUEUE + "/{id}/" + decision, user.getId())
                .header(HttpHeaders.AUTHORIZATION, AccessTokens.bearer(jwtService, admin)).exchange();
    }

    private MvcTestResult createAuction(User seller) {
        var start = Instant.now().plus(1, ChronoUnit.HOURS);
        var body = """
                {"title": "Brass lamp", "startingPrice": 1000, "minimumIncrement": 50,
                 "startTime": "%s", "endTime": "%s"}""".formatted(start, start.plus(1, ChronoUnit.DAYS));
        return mvc.post().uri("/api/v1/auctions").header(HttpHeaders.AUTHORIZATION, AccessTokens.bearer(jwtService, seller))
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }
}
