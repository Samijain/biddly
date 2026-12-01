package com.biddly.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.biddly.TestcontainersConfiguration;
import com.biddly.auction.Auction;
import com.biddly.auction.AuctionRepository;
import com.biddly.auction.AuctionStatus;
import com.biddly.bid.BidRepository;
import com.biddly.user.TestUsers;
import com.biddly.user.User;
import com.biddly.user.UserRepository;

/** R29: deny by default, and the caller's identity comes from the access token, never from the request body. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiSecurityIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JwtService jwtService;

    @Autowired
    BidRepository bidRepository;

    @Autowired
    AuctionRepository auctionRepository;

    @Autowired
    RefreshTokenRepository refreshTokenRepository;

    @Autowired
    UserRepository userRepository;

    private User asha;
    private User meera;
    private Auction draft;
    private Auction live;

    @BeforeEach
    void setUp() {
        bidRepository.deleteAll();
        auctionRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
        asha = userRepository.save(new User("Asha", "asha@test.dev"));
        meera = userRepository.save(TestUsers.approvedSeller("Meera", "meera@test.dev"));
        var start = Instant.now().plus(1, ChronoUnit.HOURS);
        draft = auctionRepository.save(new Auction(asha, null, "Asha's draft", null, null,
                new BigDecimal("100.00"), new BigDecimal("10.00"), start, start.plus(1, ChronoUnit.DAYS)));
        var running = new Auction(asha, null, "Asha's lamp", null, null, new BigDecimal("100.00"), new BigDecimal("10.00"),
                Instant.now().minus(1, ChronoUnit.HOURS), Instant.now().plus(1, ChronoUnit.DAYS));
        ReflectionTestUtils.setField(running, "status", AuctionStatus.ACTIVE);
        live = auctionRepository.save(running);
    }

    // --- Who may call what ---

    @Test
    void browsingStaysPublic() {
        assertThat(mvc.get().uri("/api/v1/auctions")).hasStatusOk();
        assertThat(mvc.get().uri("/api/v1/auctions/{id}", live.getId())).hasStatusOk();
        assertThat(mvc.get().uri("/api/v1/auctions/{id}/bids", live.getId())).hasStatusOk();
        assertThat(mvc.get().uri("/api/v1/categories")).hasStatusOk();
    }

    @Test
    void creatingAnAuctionNeedsAToken() {
        assertThat(mvc.post().uri("/api/v1/auctions").contentType(MediaType.APPLICATION_JSON).content(newAuction()))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .bodyJson()
                .extractingPath("$.code").isEqualTo("UNAUTHENTICATED");
        assertThat(auctionRepository.count()).isEqualTo(2);
    }

    @Test
    void biddingNeedsAToken() {
        assertThat(mvc.post().uri("/api/v1/auctions/{id}/bids", live.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": 100}"))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .bodyJson()
                .extractingPath("$.code").isEqualTo("UNAUTHENTICATED");
        assertThat(bidRepository.count()).isZero();
    }

    @Test
    void publishingAndCancellingNeedAToken() {
        assertThat(mvc.post().uri("/api/v1/auctions/{id}/publish", draft.getId())).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(mvc.post().uri("/api/v1/auctions/{id}/cancel", draft.getId())).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(auctionRepository.findById(draft.getId()).orElseThrow().getStatus()).isEqualTo(AuctionStatus.DRAFT);
    }

    @Test
    void myBidsNeedsAToken() {
        assertThat(mvc.get().uri("/api/v1/me/bids")).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    /** Deny by default: a path nobody listed as public is refused before Spring even looks for a controller. */
    @Test
    void anUnlistedPathNeedsATokenToo() {
        assertThat(mvc.get().uri("/api/v1/not-a-real-endpoint")).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void aForgedTokenIsRefused() {
        assertThat(mvc.post().uri("/api/v1/auctions").header(HttpHeaders.AUTHORIZATION, "Bearer not.a.jwt")
                .contentType(MediaType.APPLICATION_JSON).content(newAuction()))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\"")
                .bodyJson()
                .extractingPath("$.code").isEqualTo("INVALID_ACCESS_TOKEN");
    }

    @Test
    void anExpiredTokenIsRefused() {
        var expired = "Bearer " + jwtService.createAccessToken(asha, Instant.now().minus(1, ChronoUnit.HOURS)).value();

        assertThat(mvc.post().uri("/api/v1/auctions").header(HttpHeaders.AUTHORIZATION, expired)
                .contentType(MediaType.APPLICATION_JSON).content(newAuction()))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .bodyJson()
                .extractingPath("$.code").isEqualTo("INVALID_ACCESS_TOKEN");
    }

    @Test
    void answersABrowsersPreflightWithoutAToken() {
        assertThat(mvc.options().uri("/api/v1/auctions")
                .header(HttpHeaders.ORIGIN, "http://localhost:5180")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization,content-type"))
                .hasStatusOk()
                .hasHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5180");
    }

    // --- Identity comes from the token ---

    @Test
    void theSellerIsTheSignedInUserWhateverTheBodySays() {
        var body = newAuction().replaceFirst("\\{", "{\"sellerId\": %d, ".formatted(asha.getId()));

        assertThat(mvc.post().uri("/api/v1/auctions").header(HttpHeaders.AUTHORIZATION, AccessTokens.bearer(jwtService, meera))
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .hasStatus(HttpStatus.CREATED)
                .bodyJson()
                .extractingPath("$.seller.displayName").isEqualTo("Meera");
    }

    @Test
    void theBidderIsTheSignedInUserWhateverTheBodySays() {
        assertThat(mvc.post().uri("/api/v1/auctions/{id}/bids", live.getId())
                .header(HttpHeaders.AUTHORIZATION, AccessTokens.bearer(jwtService, meera))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"bidderId\": %d, \"amount\": 100}".formatted(asha.getId())))
                .hasStatus(HttpStatus.CREATED)
                .bodyJson()
                .extractingPath("$.bidder.id").isEqualTo(meera.getId().intValue());
    }

    @Test
    void theSellerCanPublishTheirOwnDraft() {
        assertThat(mvc.post().uri("/api/v1/auctions/{id}/publish", draft.getId())
                .header(HttpHeaders.AUTHORIZATION, AccessTokens.bearer(jwtService, asha)))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.status").isEqualTo("SCHEDULED");
    }

    // --- CHALLENGE 11c: ownership (R1) ---

    @Test
    void someoneElseCannotPublishMyDraft() {
        assertThat(mvc.post().uri("/api/v1/auctions/{id}/publish", draft.getId())
                .header(HttpHeaders.AUTHORIZATION, AccessTokens.bearer(jwtService, meera)))
                .hasStatus(HttpStatus.FORBIDDEN)
                .bodyJson()
                .extractingPath("$.code").isEqualTo("NOT_AUCTION_OWNER");
        assertThat(auctionRepository.findById(draft.getId()).orElseThrow().getStatus()).isEqualTo(AuctionStatus.DRAFT);
    }

    @Test
    void someoneElseCannotEditOrCancelMyDraft() {
        var token = AccessTokens.bearer(jwtService, meera);
        var start = Instant.now().plus(2, ChronoUnit.HOURS);
        var edit = """
                {"title": "Meera was here", "startingPrice": 100, "minimumIncrement": 10, "startTime": "%s", "endTime": "%s"}"""
                .formatted(start, start.plus(1, ChronoUnit.DAYS));

        assertThat(mvc.put().uri("/api/v1/auctions/{id}", draft.getId()).header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON).content(edit))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(mvc.post().uri("/api/v1/auctions/{id}/cancel", draft.getId()).header(HttpHeaders.AUTHORIZATION, token))
                .hasStatus(HttpStatus.FORBIDDEN);

        var reloaded = auctionRepository.findById(draft.getId()).orElseThrow();
        assertThat(reloaded.getTitle()).isEqualTo("Asha's draft");
        assertThat(reloaded.getStatus()).isEqualTo(AuctionStatus.DRAFT);
    }

    private static String newAuction() {
        var start = Instant.now().plus(1, ChronoUnit.HOURS);
        return """
                {"title": "Brass lamp", "startingPrice": 500, "minimumIncrement": 50, "startTime": "%s", "endTime": "%s"}"""
                .formatted(start, start.plus(1, ChronoUnit.DAYS));
    }
}
