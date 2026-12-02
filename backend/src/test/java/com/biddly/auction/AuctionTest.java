package com.biddly.auction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;

import com.biddly.category.Category;
import com.biddly.common.BusinessRuleException;
import com.biddly.user.User;

/**
 * Pure unit tests for the auction lifecycle rules on the entity itself: no Spring, no mocks, no database.
 */
class AuctionTest {

    private static final Instant NOW = Instant.parse("2026-11-04T10:00:00Z");

    @Test
    void publishesDraftThatHasStartedAsActive() {
        var auction = draft(NOW, NOW.plus(1, ChronoUnit.DAYS));

        auction.publish(NOW);

        assertThat(auction.getStatus()).isEqualTo(AuctionStatus.ACTIVE);
    }

    @Test
    void aLatePublishOpensBiddingNowAndMovesTheStartTime() {
        var plannedEnd = NOW.plus(1, ChronoUnit.DAYS);
        var auction = draft(NOW.minus(51, ChronoUnit.MINUTES), plannedEnd);

        auction.publish(NOW);

        assertThat(auction.getStatus()).isEqualTo(AuctionStatus.ACTIVE);
        assertThat(auction.getStartTime()).isEqualTo(NOW);
        assertThat(auction.getEndTime()).isEqualTo(plannedEnd);
    }

    @Test
    void aLatePublishStillNeedsTenMinutesOfBiddingLeft() {
        var start = NOW.minus(1, ChronoUnit.HOURS);
        var auction = draft(start, NOW.plus(9, ChronoUnit.MINUTES));

        assertThatThrownBy(() -> auction.publish(NOW))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("AUCTION_TOO_SHORT");
        assertThat(auction.getStatus()).isEqualTo(AuctionStatus.DRAFT);
        assertThat(auction.getStartTime()).isEqualTo(start);
    }

    @Test
    void aLatePublishWithExactlyTenMinutesLeftIsAllowed() {
        var auction = draft(NOW.minus(1, ChronoUnit.HOURS), NOW.plus(10, ChronoUnit.MINUTES));

        auction.publish(NOW);

        assertThat(auction.getStatus()).isEqualTo(AuctionStatus.ACTIVE);
    }

    @Test
    void anOnTimePublishKeepsTheStartTime() {
        var start = NOW.plus(1, ChronoUnit.HOURS);
        var auction = draft(start, NOW.plus(1, ChronoUnit.DAYS));

        auction.publish(NOW);

        assertThat(auction.getStartTime()).isEqualTo(start);
    }

    @Test
    void publishesDraftThatStartsLaterAsScheduled() {
        var auction = draft(NOW.plus(1, ChronoUnit.HOURS), NOW.plus(1, ChronoUnit.DAYS));

        auction.publish(NOW);

        assertThat(auction.getStatus()).isEqualTo(AuctionStatus.SCHEDULED);
    }

    @Test
    void rejectsPublishingAnAuctionThatIsNotADraft() {
        var auction = draft(NOW, NOW.plus(1, ChronoUnit.DAYS));
        withStatus(auction, AuctionStatus.ACTIVE);

        assertThatThrownBy(() -> auction.publish(NOW))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("AUCTION_NOT_DRAFT");
        assertThat(auction.getStatus()).isEqualTo(AuctionStatus.ACTIVE);
    }

    @Test
    void rejectsPublishingADraftThatHasAlreadyEnded() {
        var auction = draft(NOW.minus(2, ChronoUnit.DAYS), NOW);

        assertThatThrownBy(() -> auction.publish(NOW))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("AUCTION_ALREADY_ENDED");
        assertThat(auction.getStatus()).isEqualTo(AuctionStatus.DRAFT);
    }

    @ParameterizedTest
    @EnumSource(value = AuctionStatus.class, names = {"DRAFT", "SCHEDULED", "ACTIVE"})
    void cancelsAnAuctionThatHasNotFinished(AuctionStatus status) {
        var auction = draft(NOW, NOW.plus(1, ChronoUnit.DAYS));
        withStatus(auction, status);

        auction.cancel();

        assertThat(auction.getStatus()).isEqualTo(AuctionStatus.CANCELLED);
    }

    @ParameterizedTest
    @EnumSource(value = AuctionStatus.class, names = {"COMPLETED", "CANCELLED"})
    void rejectsCancellingAFinishedAuction(AuctionStatus status) {
        var auction = draft(NOW, NOW.plus(1, ChronoUnit.DAYS));
        withStatus(auction, status);

        assertThatThrownBy(auction::cancel)
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("AUCTION_NOT_CANCELLABLE");
        assertThat(auction.getStatus()).isEqualTo(status);
    }

    @Test
    void rejectsCancellingAnAuctionThatHasBids() {
        var auction = new Auction(user(1L, "Asha Seller"), null, "Vintage clock", "Brass, 1920s", null,
                new BigDecimal("1000.00"), new BigDecimal("50.00"), NOW.minus(1, ChronoUnit.HOURS), NOW.plus(1, ChronoUnit.HOURS));
        withStatus(auction, AuctionStatus.ACTIVE);
        auction.acceptBid(user(2L, "Rohan Bidder"), new BigDecimal("1000.00"), NOW);

        assertThatThrownBy(auction::cancel)
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("AUCTION_HAS_BIDS");
        assertThat(auction.getStatus()).isEqualTo(AuctionStatus.ACTIVE);
    }

    @Nested
    class UpdateDetails {

        private final Category watches = new Category("Watches", "watches");
        private final Instant newStart = NOW.plus(2, ChronoUnit.HOURS);
        private final Instant newEnd = NOW.plus(3, ChronoUnit.DAYS);

        @Test
        void replacesEveryDetailOfADraft() {
            var auction = draft(NOW, NOW.plus(1, ChronoUnit.DAYS));

            auction.updateDetails(watches, "Pocket watch", "Silver, 1890s", "https://img.test/watch.jpg",
                    new BigDecimal("2500.00"), new BigDecimal("100.00"), newStart, newEnd);

            assertThat(auction.getCategory()).isSameAs(watches);
            assertThat(auction.getTitle()).isEqualTo("Pocket watch");
            assertThat(auction.getDescription()).isEqualTo("Silver, 1890s");
            assertThat(auction.getCoverImageUrl()).isEqualTo("https://img.test/watch.jpg");
            assertThat(auction.getStartingPrice()).isEqualByComparingTo("2500.00");
            assertThat(auction.getMinimumIncrement()).isEqualByComparingTo("100.00");
            assertThat(auction.getStartTime()).isEqualTo(newStart);
            assertThat(auction.getEndTime()).isEqualTo(newEnd);
            assertThat(auction.getStatus()).isEqualTo(AuctionStatus.DRAFT);
        }

        @Test
        void resetsCurrentPriceToTheNewStartingPrice() {
            var auction = draft(NOW, NOW.plus(1, ChronoUnit.DAYS));

            auction.updateDetails(null, "Vintage clock", null, null,
                    new BigDecimal("750.00"), new BigDecimal("50.00"), newStart, newEnd);

            assertThat(auction.getCurrentPrice()).isEqualByComparingTo("750.00");
        }

        @Test
        void clearsOptionalFieldsThatAreSentAsNull() {
            var auction = draft(NOW, NOW.plus(1, ChronoUnit.DAYS));
            auction.updateDetails(watches, "Vintage clock", "Brass, 1920s", "https://img.test/clock.jpg",
                    new BigDecimal("1000.00"), new BigDecimal("50.00"), newStart, newEnd);

            auction.updateDetails(null, "Vintage clock", null, null,
                    new BigDecimal("1000.00"), new BigDecimal("50.00"), newStart, newEnd);

            assertThat(auction.getCategory()).isNull();
            assertThat(auction.getDescription()).isNull();
            assertThat(auction.getCoverImageUrl()).isNull();
        }

        @ParameterizedTest
        @EnumSource(value = AuctionStatus.class, names = {"SCHEDULED", "ACTIVE", "COMPLETED", "CANCELLED"})
        void rejectsEditingAnAuctionThatIsNotADraft(AuctionStatus status) {
            var auction = draft(NOW, NOW.plus(1, ChronoUnit.DAYS));
            withStatus(auction, status);

            assertThatThrownBy(() -> auction.updateDetails(watches, "Pocket watch", null, null,
                    new BigDecimal("2500.00"), new BigDecimal("100.00"), newStart, newEnd))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("AUCTION_NOT_EDITABLE");
            assertThat(auction.getTitle()).isEqualTo("Vintage clock");
            assertThat(auction.getStartingPrice()).isEqualByComparingTo("1000.00");
        }
    }

    @Nested
    class AcceptBid {

        private final User seller = user(1L, "Asha Seller");
        private final User rohan = user(2L, "Rohan Bidder");
        private final User meera = user(3L, "Meera Bidder");

        /** Starting price 1000.00, increment 50.00, ends one hour after NOW. */
        private Auction liveAuction() {
            var auction = new Auction(seller, null, "Vintage clock", "Brass, 1920s", null,
                    new BigDecimal("1000.00"), new BigDecimal("50.00"),
                    NOW.minus(1, ChronoUnit.HOURS), NOW.plus(1, ChronoUnit.HOURS));
            withStatus(auction, AuctionStatus.ACTIVE);
            return auction;
        }

        @Test
        void acceptsAFirstBidEqualToTheStartingPrice() {
            var auction = liveAuction();

            auction.acceptBid(rohan, new BigDecimal("1000.00"), NOW);

            assertThat(auction.getCurrentPrice()).isEqualByComparingTo("1000.00");
            assertThat(auction.getLeadingBidder()).isSameAs(rohan);
        }

        @Test
        void rejectsAFirstBidBelowTheStartingPrice() {
            var auction = liveAuction();

            assertThatThrownBy(() -> auction.acceptBid(rohan, new BigDecimal("999.99"), NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("BID_TOO_LOW");
            assertThat(auction.getCurrentPrice()).isEqualByComparingTo("1000.00");
            assertThat(auction.getLeadingBidder()).isNull();
        }

        @Test
        void requiresTheIncrementOnceThereIsABid() {
            var auction = liveAuction();
            auction.acceptBid(rohan, new BigDecimal("1000.00"), NOW);

            assertThatThrownBy(() -> auction.acceptBid(meera, new BigDecimal("1049.99"), NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("BID_TOO_LOW");
            assertThat(auction.getLeadingBidder()).isSameAs(rohan);

            auction.acceptBid(meera, new BigDecimal("1050.00"), NOW);

            assertThat(auction.getCurrentPrice()).isEqualByComparingTo("1050.00");
            assertThat(auction.getLeadingBidder()).isSameAs(meera);
        }

        @Test
        void acceptsABidAboveTheMinimum() {
            var auction = liveAuction();

            auction.acceptBid(rohan, new BigDecimal("1800.00"), NOW);

            assertThat(auction.getCurrentPrice()).isEqualByComparingTo("1800.00");
        }

        /** Decided 2026-11-16: the leader may raise their own bid, with the usual increment (R26). */
        @Test
        void letsTheLeaderRaiseTheirOwnBid() {
            var auction = liveAuction();
            auction.acceptBid(rohan, new BigDecimal("1000.00"), NOW);

            assertThatThrownBy(() -> auction.acceptBid(rohan, new BigDecimal("1049.99"), NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("BID_TOO_LOW");

            auction.acceptBid(rohan, new BigDecimal("1050.00"), NOW);

            assertThat(auction.getCurrentPrice()).isEqualByComparingTo("1050.00");
            assertThat(auction.getLeadingBidder()).isSameAs(rohan);
        }

        @ParameterizedTest
        @EnumSource(value = AuctionStatus.class, names = {"DRAFT", "SCHEDULED", "COMPLETED", "CANCELLED"})
        void rejectsBidsWhenTheAuctionIsNotActive(AuctionStatus status) {
            var auction = liveAuction();
            withStatus(auction, status);

            assertThatThrownBy(() -> auction.acceptBid(rohan, new BigDecimal("1000.00"), NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("AUCTION_NOT_ACTIVE");
            assertThat(auction.getLeadingBidder()).isNull();
        }

        @Test
        void rejectsABidThatArrivesExactlyAtTheEndTime() {
            var auction = liveAuction();

            assertThatThrownBy(() -> auction.acceptBid(rohan, new BigDecimal("1000.00"), auction.getEndTime()))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("AUCTION_CLOSED");
            assertThat(auction.getLeadingBidder()).isNull();
        }

        @Test
        void rejectsTheSellerBiddingOnTheirOwnAuction() {
            var auction = liveAuction();
            // The same person, loaded as a different object: compare identities, not object references.
            var sellerLoadedAgain = user(1L, "Asha Seller");

            assertThatThrownBy(() -> auction.acceptBid(sellerLoadedAgain, new BigDecimal("1000.00"), NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("SELF_BIDDING_NOT_ALLOWED");
            assertThat(auction.getLeadingBidder()).isNull();
        }
    }

    @Nested
    class Start {

        @Test
        void startsAScheduledAuctionWhenItsStartTimeArrives() {
            var auction = owned(NOW, NOW.plus(1, ChronoUnit.DAYS), AuctionStatus.SCHEDULED);

            auction.start(NOW);

            assertThat(auction.getStatus()).isEqualTo(AuctionStatus.ACTIVE);
        }

        @Test
        void rejectsStartingBeforeTheStartTime() {
            var auction = owned(NOW.plus(1, ChronoUnit.MINUTES), NOW.plus(1, ChronoUnit.DAYS), AuctionStatus.SCHEDULED);

            assertThatThrownBy(() -> auction.start(NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("START_TIME_NOT_REACHED");
            assertThat(auction.getStatus()).isEqualTo(AuctionStatus.SCHEDULED);
        }

        @ParameterizedTest
        @EnumSource(value = AuctionStatus.class, names = {"DRAFT", "ACTIVE", "COMPLETED", "CANCELLED"})
        void startsOnlyScheduledAuctions(AuctionStatus status) {
            var auction = owned(NOW.minus(1, ChronoUnit.HOURS), NOW.plus(1, ChronoUnit.DAYS), status);

            assertThatThrownBy(() -> auction.start(NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("AUCTION_NOT_SCHEDULED");
            assertThat(auction.getStatus()).isEqualTo(status);
        }
    }

    @Nested
    class Complete {

        @Test
        void completesAnActiveAuctionExactlyAtItsEndTime() {
            var auction = owned(NOW.minus(1, ChronoUnit.DAYS), NOW, AuctionStatus.ACTIVE);

            auction.complete(NOW);

            assertThat(auction.getStatus()).isEqualTo(AuctionStatus.COMPLETED);
        }

        @Test
        void keepsTheLeadingBidderAsTheWinner() {
            var auction = owned(NOW.minus(1, ChronoUnit.DAYS), NOW.plus(1, ChronoUnit.MINUTES), AuctionStatus.ACTIVE);
            var rohan = user(2L, "Rohan Bidder");
            auction.acceptBid(rohan, new BigDecimal("1200.00"), NOW);

            auction.complete(NOW.plus(1, ChronoUnit.MINUTES));

            assertThat(auction.getStatus()).isEqualTo(AuctionStatus.COMPLETED);
            assertThat(auction.getLeadingBidder()).isSameAs(rohan);
            assertThat(auction.getCurrentPrice()).isEqualByComparingTo("1200.00");
        }

        @Test
        void closesWithoutAWinnerWhenNobodyBid() {
            var auction = owned(NOW.minus(1, ChronoUnit.DAYS), NOW, AuctionStatus.ACTIVE);

            auction.complete(NOW);

            assertThat(auction.getStatus()).isEqualTo(AuctionStatus.COMPLETED);
            assertThat(auction.getLeadingBidder()).isNull();
        }

        @Test
        void rejectsCompletingBeforeTheEndTime() {
            var auction = owned(NOW.minus(1, ChronoUnit.DAYS), NOW.plus(1, ChronoUnit.SECONDS), AuctionStatus.ACTIVE);

            assertThatThrownBy(() -> auction.complete(NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("END_TIME_NOT_REACHED");
            assertThat(auction.getStatus()).isEqualTo(AuctionStatus.ACTIVE);
        }

        @ParameterizedTest
        @EnumSource(value = AuctionStatus.class, names = {"DRAFT", "SCHEDULED", "COMPLETED", "CANCELLED"})
        void completesOnlyActiveAuctions(AuctionStatus status) {
            var auction = owned(NOW.minus(1, ChronoUnit.DAYS), NOW, status);

            assertThatThrownBy(() -> auction.complete(NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("AUCTION_NOT_ACTIVE");
            assertThat(auction.getStatus()).isEqualTo(status);
        }

        @Test
        void acceptsNoBidsOnceCompleted() {
            var auction = owned(NOW.minus(1, ChronoUnit.DAYS), NOW, AuctionStatus.ACTIVE);
            auction.complete(NOW);

            assertThatThrownBy(() -> auction.acceptBid(user(2L, "Rohan Bidder"), new BigDecimal("5000.00"), NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("AUCTION_NOT_ACTIVE");
        }
    }

    /** An auction sold by Asha (id 1), so bids from other users are allowed. Price 1000.00, increment 50.00. */
    private static Auction owned(Instant start, Instant end, AuctionStatus status) {
        var auction = new Auction(user(1L, "Asha Seller"), null, "Vintage clock", "Brass, 1920s", null,
                new BigDecimal("1000.00"), new BigDecimal("50.00"), start, end);
        withStatus(auction, status);
        return auction;
    }

    private static User user(Long id, String name) {
        var user = new User(name, name.toLowerCase().replace(' ', '.') + "@test.dev");
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    private static Auction draft(Instant start, Instant end) {
        return new Auction(new User("Asha", "asha@test.dev"), null, "Vintage clock", "Brass, 1920s", null,
                new BigDecimal("1000.00"), new BigDecimal("50.00"), start, end);
    }

    /** Auction has no status setter on purpose; tests reach other states through reflection instead. */
    private static void withStatus(Auction auction, AuctionStatus status) {
        ReflectionTestUtils.setField(auction, "status", status);
    }
}
