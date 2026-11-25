package com.biddly.bid;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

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
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.biddly.TestcontainersConfiguration;
import com.biddly.auction.Auction;
import com.biddly.auction.AuctionRepository;
import com.biddly.auction.AuctionStatus;
import com.biddly.auth.AccessTokens;
import com.biddly.auth.JwtService;
import com.biddly.user.User;
import com.biddly.user.UserRepository;

/**
 * GET /api/v1/me/bids (US-24). The bids are placed through the real API, in this order:
 * <ol>
 *   <li>Rohan bids 100 on the vase</li>
 *   <li>Priya bids 100 on the lamp</li>
 *   <li>Priya bids 100 on the clock</li>
 *   <li>Rohan bids 110 on the clock</li>
 *   <li>Priya bids 110 on the lamp</li>
 *   <li>Rohan bids 120 on the clock</li>
 * </ol>
 * The clock has the newest activity overall, but Priya's own latest bid is on the lamp, so the lamp comes first for her.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MyBidsIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JwtService jwtService;

    @Autowired
    BidRepository bidRepository;

    @Autowired
    AuctionRepository auctionRepository;

    @Autowired
    UserRepository userRepository;

    private User priya;
    private User rohan;
    private User asha;
    private Auction lamp;
    private Auction clock;
    private Auction vase;

    @BeforeEach
    void setUp() {
        bidRepository.deleteAll();
        auctionRepository.deleteAll();
        userRepository.deleteAll();
        var seller = userRepository.save(new User("Seller", "seller@test.dev"));
        priya = userRepository.save(new User("Priya", "priya@test.dev"));
        rohan = userRepository.save(new User("Rohan", "rohan@test.dev"));
        asha = userRepository.save(new User("Asha", "asha@test.dev"));
        lamp = live(seller, "Lamp");
        clock = live(seller, "Clock");
        vase = live(seller, "Vase");

        bid(rohan, vase, 100);
        bid(priya, lamp, 100);
        bid(priya, clock, 100);
        bid(rohan, clock, 110);
        bid(priya, lamp, 110);
        bid(rohan, clock, 120);
    }

    @Test
    void listsOneEntryPerAuctionWithMyHighestBid() {
        var result = myBids(priya);

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$.length()").isEqualTo(2);
        assertThat(result).bodyJson().extractingPath("$[0].title").isEqualTo("Lamp");
        assertThat(result).bodyJson().extractingPath("$[0].myHighestBid").isEqualTo(110.0);
        assertThat(result).bodyJson().extractingPath("$[0].currentPrice").isEqualTo(110.0);
        assertThat(result).bodyJson().extractingPath("$[0].leading").isEqualTo(true);
        assertThat(result).bodyJson().extractingPath("$[1].title").isEqualTo("Clock");
        assertThat(result).bodyJson().extractingPath("$[1].myHighestBid").isEqualTo(100.0);
        assertThat(result).bodyJson().extractingPath("$[1].currentPrice").isEqualTo(120.0);
        assertThat(result).bodyJson().extractingPath("$[1].leading").isEqualTo(false);
    }

    @Test
    void sortsByMyLatestBidNotTheAuctionsLatestActivity() {
        var result = myBids(priya);

        assertThat(result).bodyJson().extractingPath("$[*].auctionId").isEqualTo(
                List.of(lamp.getId().intValue(), clock.getId().intValue()));
    }

    @Test
    void onlyCountsMyOwnBids() {
        var result = myBids(rohan);

        assertThat(result).bodyJson().extractingPath("$[*].title").isEqualTo(List.of("Clock", "Vase"));
        assertThat(result).bodyJson().extractingPath("$[0].myHighestBid").isEqualTo(120.0);
        assertThat(result).bodyJson().extractingPath("$[0].leading").isEqualTo(true);
    }

    @Test
    void isEmptyForSomeoneWhoNeverBid() {
        assertThat(myBids(asha)).hasStatusOk().bodyJson().extractingPath("$.length()").isEqualTo(0);
    }

    @Test
    void keepsFinishedAuctionsAndTheirStatus() {
        var finished = auctionRepository.findById(lamp.getId()).orElseThrow();
        ReflectionTestUtils.setField(finished, "status", AuctionStatus.COMPLETED);
        auctionRepository.save(finished);

        var result = myBids(priya);

        assertThat(result).bodyJson().extractingPath("$[0].status").isEqualTo("COMPLETED");
        assertThat(result).bodyJson().extractingPath("$[0].leading").isEqualTo(true);
    }

    private Auction live(User seller, String title) {
        var auction = new Auction(seller, null, title, null, null, new BigDecimal("100.00"), new BigDecimal("10.00"),
                Instant.now().minus(1, ChronoUnit.HOURS), Instant.now().plus(1, ChronoUnit.DAYS));
        ReflectionTestUtils.setField(auction, "status", AuctionStatus.ACTIVE);
        return auctionRepository.save(auction);
    }

    private void bid(User bidder, Auction auction, int amount) {
        assertThat(mvc.post().uri("/api/v1/auctions/{id}/bids", auction.getId())
                .header(HttpHeaders.AUTHORIZATION, AccessTokens.bearer(jwtService, bidder))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": %d}".formatted(amount)))
                .hasStatus(HttpStatus.CREATED);
    }

    private MvcTestResult myBids(User user) {
        return mvc.get().uri("/api/v1/me/bids").header(HttpHeaders.AUTHORIZATION, AccessTokens.bearer(jwtService, user)).exchange();
    }
}
