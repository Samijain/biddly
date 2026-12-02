package com.biddly.auction;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.biddly.TestcontainersConfiguration;
import com.biddly.auth.AccessTokens;
import com.biddly.auth.JwtService;
import com.biddly.auth.RefreshTokenRepository;
import com.biddly.bid.BidRepository;
import com.biddly.user.TestUsers;
import com.biddly.user.User;
import com.biddly.user.UserRepository;

/** Who may see what (R33, R34): drafts are private to their seller; the public list shows only public statuses. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuctionVisibilityIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    AuctionRepository auctionRepository;

    @Autowired
    UserRepository userRepository;

    @Autowired
    BidRepository bidRepository;

    @Autowired
    RefreshTokenRepository refreshTokenRepository;

    @Autowired
    JwtService jwtService;

    private User asha;
    private User rohan;
    private Auction ashasDraft;

    @BeforeEach
    void setUp() {
        bidRepository.deleteAll();
        auctionRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
        asha = userRepository.save(TestUsers.approvedSeller("Asha", "asha@test.dev"));
        rohan = userRepository.save(TestUsers.approvedSeller("Rohan", "rohan@test.dev"));
        ashasDraft = auctionRepository.save(auction(asha, "Asha's draft lamp"));
    }

    // --- R33: a draft is private to its seller ---

    @Test
    void theSellerSeesTheirOwnDraft() {
        assertThat(mvc.get().uri("/api/v1/auctions/{id}", ashasDraft.getId()).header(HttpHeaders.AUTHORIZATION, bearer(asha)))
                .hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("DRAFT");
    }

    @Test
    void aVisitorGetsTheSame404AsForAnIdThatDoesNotExist() {
        var draft = mvc.get().uri("/api/v1/auctions/{id}", ashasDraft.getId()).exchange();
        var missing = mvc.get().uri("/api/v1/auctions/{id}", 999_999).exchange();

        assertThat(draft).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(draft).bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");
        assertThat(missing).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void anotherSignedInUserCannotSeeTheDraftEither() {
        assertThat(mvc.get().uri("/api/v1/auctions/{id}", ashasDraft.getId()).header(HttpHeaders.AUTHORIZATION, bearer(rohan)))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void onceItIsPublishedEveryoneCanSeeIt() {
        ashasDraft.publish(Instant.now());
        auctionRepository.save(ashasDraft);

        assertThat(mvc.get().uri("/api/v1/auctions/{id}", ashasDraft.getId())).hasStatusOk();
    }

    // --- R34: the public list ---

    @ParameterizedTest
    @EnumSource(value = AuctionStatus.class, names = { "DRAFT", "CANCELLED" })
    void thePublicListRefusesPrivateStatuses(AuctionStatus status) {
        var result = mvc.get().uri("/api/v1/auctions?status={status}", status).exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("STATUS_NOT_PUBLIC");
    }

    @ParameterizedTest
    @EnumSource(value = AuctionStatus.class, names = { "SCHEDULED", "ACTIVE", "COMPLETED" })
    void thePublicListAcceptsPublicStatuses(AuctionStatus status) {
        assertThat(mvc.get().uri("/api/v1/auctions?status={status}", status)).hasStatusOk();
    }

    // --- "My auctions" ---

    @Test
    void myAuctionsNeedsSignIn() {
        assertThat(mvc.get().uri("/api/v1/me/auctions")).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void myAuctionsListsOnlyMineInEveryStatusNewestFirst() {
        var published = auction(asha, "Asha's published vase");
        published.publish(Instant.now());
        published = auctionRepository.save(published);
        auctionRepository.save(auction(rohan, "Rohan's draft clock"));

        var result = mvc.get().uri("/api/v1/me/auctions").header(HttpHeaders.AUTHORIZATION, bearer(asha)).exchange();

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$[*].id").asArray()
                .containsExactly(published.getId().intValue(), ashasDraft.getId().intValue());
        assertThat(result).bodyJson().extractingPath("$[1].status").isEqualTo("DRAFT");
    }

    // --- R35: admins see everything ---

    @Test
    void anAdminCanOpenAnySellersDraft() {
        var admin = userRepository.save(TestUsers.admin("Admin", "admin@test.dev"));

        assertThat(mvc.get().uri("/api/v1/auctions/{id}", ashasDraft.getId()).header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("DRAFT");
    }

    @Test
    void allAuctionsListsEverySellersAuctionsInEveryStatusNewestFirst() {
        var admin = userRepository.save(TestUsers.admin("Admin", "admin@test.dev"));
        var cancelled = auction(rohan, "Rohan's cancelled clock");
        cancelled.cancel();
        cancelled = auctionRepository.save(cancelled);

        var result = mvc.get().uri("/api/v1/admin/auctions").header(HttpHeaders.AUTHORIZATION, bearer(admin)).exchange();

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$[*].id").asArray()
                .containsExactly(cancelled.getId().intValue(), ashasDraft.getId().intValue());
        assertThat(result).bodyJson().extractingPath("$[0].seller.displayName").isEqualTo("Rohan");
    }

    @Test
    void allAuctionsIsOnlyForAdmins() {
        assertThat(mvc.get().uri("/api/v1/admin/auctions")).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(mvc.get().uri("/api/v1/admin/auctions").header(HttpHeaders.AUTHORIZATION, bearer(asha)))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    private String bearer(User user) {
        return AccessTokens.bearer(jwtService, user);
    }

    private static Auction auction(User seller, String title) {
        var start = Instant.now().plus(1, ChronoUnit.HOURS);
        return new Auction(seller, null, title, "A test item", null,
                new BigDecimal("100.00"), new BigDecimal("10.00"), start, start.plus(1, ChronoUnit.DAYS));
    }
}
