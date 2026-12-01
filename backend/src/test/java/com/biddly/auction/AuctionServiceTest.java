package com.biddly.auction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;

import com.biddly.auction.dto.CreateAuctionRequest;
import com.biddly.auction.dto.UpdateAuctionRequest;
import com.biddly.category.Category;
import com.biddly.category.CategoryRepository;
import com.biddly.common.BusinessRuleException;
import com.biddly.common.ForbiddenException;
import com.biddly.common.ResourceNotFoundException;
import com.biddly.user.SellerStatus;
import com.biddly.user.TestUsers;
import com.biddly.user.User;
import com.biddly.user.UserRepository;

/**
 * Pure unit tests: no Spring, no database. Dependencies are Mockito mocks and time is frozen.
 */
class AuctionServiceTest {

    private static final Instant NOW = Instant.parse("2026-10-13T10:00:00Z");
    private static final Long SELLER_ID = 1L;
    private static final Long SOMEONE_ELSE_ID = 2L;

    private AuctionRepository auctionRepository;
    private UserRepository userRepository;
    private CategoryRepository categoryRepository;
    private AuctionService service;

    @BeforeEach
    void setUp() {
        auctionRepository = mock(AuctionRepository.class);
        userRepository = mock(UserRepository.class);
        categoryRepository = mock(CategoryRepository.class);
        var clock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = new AuctionService(auctionRepository, userRepository, categoryRepository, new AuctionMapper(), clock);

        when(auctionRepository.save(any(Auction.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(userRepository.findById(SELLER_ID)).thenReturn(Optional.of(TestUsers.approvedSeller("Asha", "asha@test.dev")));
    }

    @Test
    void createsDraftAuctionWithCurrentPriceEqualToStartingPrice() {
        var response = service.createAuction(request(NOW.plus(1, ChronoUnit.HOURS), NOW.plus(2, ChronoUnit.DAYS)), SELLER_ID);

        assertThat(response.status()).isEqualTo(AuctionStatus.DRAFT);
        assertThat(response.currentPrice()).isEqualByComparingTo("1000.00");
        verify(auctionRepository).save(any(Auction.class));
    }

    @Test
    void rejectsStartTimeInThePast() {
        assertThatThrownBy(() -> service.createAuction(request(NOW.minus(1, ChronoUnit.MINUTES), NOW.plus(1, ChronoUnit.DAYS)), SELLER_ID))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("START_TIME_IN_PAST");
        verify(auctionRepository, never()).save(any());
    }

    @Test
    void rejectsEndTimeThatIsNotAfterStartTime() {
        var start = NOW.plus(1, ChronoUnit.HOURS);
        assertThatThrownBy(() -> service.createAuction(request(start, start), SELLER_ID))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("INVALID_TIME_WINDOW");
        verify(auctionRepository, never()).save(any());
    }

    @Test
    void acceptsAnAuctionOfExactlyTenMinutes() {
        var start = NOW.plus(1, ChronoUnit.HOURS);

        var response = service.createAuction(request(start, start.plus(10, ChronoUnit.MINUTES)), SELLER_ID);

        assertThat(response.status()).isEqualTo(AuctionStatus.DRAFT);
    }

    @Test
    void rejectsAnAuctionShorterThanTenMinutes() {
        var start = NOW.plus(1, ChronoUnit.HOURS);

        assertThatThrownBy(() -> service.createAuction(request(start, start.plus(9, ChronoUnit.MINUTES).plusSeconds(59)), SELLER_ID))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("AUCTION_TOO_SHORT");
        verify(auctionRepository, never()).save(any());
    }

    @Test
    void acceptsAnAuctionOfExactly120Days() {
        var start = NOW.plus(1, ChronoUnit.HOURS);

        var response = service.createAuction(request(start, start.plus(120, ChronoUnit.DAYS)), SELLER_ID);

        assertThat(response.status()).isEqualTo(AuctionStatus.DRAFT);
    }

    @Test
    void rejectsAnAuctionLongerThan120Days() {
        var start = NOW.plus(1, ChronoUnit.HOURS);

        assertThatThrownBy(() -> service.createAuction(request(start, start.plus(120, ChronoUnit.DAYS).plusSeconds(1)), SELLER_ID))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("AUCTION_TOO_LONG");
        verify(auctionRepository, never()).save(any());
    }

    @Test
    void rejectsUnknownSeller() {
        when(userRepository.findById(SELLER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createAuction(request(NOW.plus(1, ChronoUnit.HOURS), NOW.plus(1, ChronoUnit.DAYS)), SELLER_ID))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(auctionRepository, never()).save(any());
    }

    @Test
    void rejectsUnknownCategory() {
        when(categoryRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createAuction(request(NOW.plus(1, ChronoUnit.HOURS), NOW.plus(1, ChronoUnit.DAYS), 99L), SELLER_ID))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Category 99");
        verify(auctionRepository, never()).save(any());
    }

    @Nested
    class PublishAndCancel {

        @Test
        void publishesAndReturnsTheNewStatus() {
            when(auctionRepository.findById(5L)).thenReturn(Optional.of(draft(NOW.plus(1, ChronoUnit.HOURS))));

            var response = service.publishAuction(5L, SELLER_ID);

            assertThat(response.status()).isEqualTo(AuctionStatus.SCHEDULED);
        }

        @Test
        void rejectsPublishingAnUnknownAuction() {
            when(auctionRepository.findById(5L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.publishAuction(5L, SELLER_ID))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("Auction 5");
        }

        @Test
        void cancelsAndReturnsTheNewStatus() {
            when(auctionRepository.findById(5L)).thenReturn(Optional.of(draft(NOW.plus(1, ChronoUnit.HOURS))));

            var response = service.cancelAuction(5L, SELLER_ID);

            assertThat(response.status()).isEqualTo(AuctionStatus.CANCELLED);
        }

        @Test
        void rejectsCancellingAnUnknownAuction() {
            when(auctionRepository.findById(5L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.cancelAuction(5L, SELLER_ID))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("Auction 5");
        }
    }

    @Nested
    class UpdateAuction {

        @Test
        void updatesADraftWithoutCallingSave() {
            when(auctionRepository.findById(5L)).thenReturn(Optional.of(draft(NOW.plus(1, ChronoUnit.HOURS))));
            when(categoryRepository.findById(3L)).thenReturn(Optional.of(new Category("Watches", "watches")));

            var response = service.updateAuction(5L, update(NOW.plus(2, ChronoUnit.HOURS), NOW.plus(3, ChronoUnit.DAYS), 3L), SELLER_ID);

            assertThat(response.title()).isEqualTo("Pocket watch");
            assertThat(response.category().name()).isEqualTo("Watches");
            assertThat(response.startingPrice()).isEqualByComparingTo("2500.00");
            assertThat(response.currentPrice()).isEqualByComparingTo("2500.00");
            assertThat(response.status()).isEqualTo(AuctionStatus.DRAFT);
            verify(auctionRepository, never()).save(any());
        }

        @Test
        void rejectsAnUnknownAuction() {
            when(auctionRepository.findById(5L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.updateAuction(5L, update(NOW.plus(1, ChronoUnit.HOURS), NOW.plus(1, ChronoUnit.DAYS), null), SELLER_ID))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("Auction 5");
        }

        @Test
        void rejectsStartTimeInThePast() {
            var auction = draft(NOW.plus(1, ChronoUnit.HOURS));
            when(auctionRepository.findById(5L)).thenReturn(Optional.of(auction));

            assertThatThrownBy(() -> service.updateAuction(5L, update(NOW.minus(1, ChronoUnit.MINUTES), NOW.plus(1, ChronoUnit.DAYS), null), SELLER_ID))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("START_TIME_IN_PAST");
            assertThat(auction.getTitle()).isEqualTo("Vintage clock");
        }

        @Test
        void rejectsEndTimeThatIsNotAfterStartTime() {
            var auction = draft(NOW.plus(1, ChronoUnit.HOURS));
            when(auctionRepository.findById(5L)).thenReturn(Optional.of(auction));
            var start = NOW.plus(2, ChronoUnit.HOURS);

            assertThatThrownBy(() -> service.updateAuction(5L, update(start, start, null), SELLER_ID))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("INVALID_TIME_WINDOW");
        }

        @Test
        void appliesTheLengthLimitsToEditsToo() {
            var auction = draft(NOW.plus(1, ChronoUnit.HOURS));
            when(auctionRepository.findById(5L)).thenReturn(Optional.of(auction));
            var start = NOW.plus(2, ChronoUnit.HOURS);

            assertThatThrownBy(() -> service.updateAuction(5L, update(start, start.plus(5, ChronoUnit.MINUTES), null), SELLER_ID))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("AUCTION_TOO_SHORT");
            assertThatThrownBy(() -> service.updateAuction(5L, update(start, start.plus(121, ChronoUnit.DAYS), null), SELLER_ID))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("AUCTION_TOO_LONG");
            assertThat(auction.getTitle()).isEqualTo("Vintage clock");
            assertThat(auction.getTitle()).isEqualTo("Vintage clock");
        }

        @Test
        void rejectsAnUnknownCategory() {
            when(auctionRepository.findById(5L)).thenReturn(Optional.of(draft(NOW.plus(1, ChronoUnit.HOURS))));
            when(categoryRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.updateAuction(5L, update(NOW.plus(1, ChronoUnit.HOURS), NOW.plus(1, ChronoUnit.DAYS), 99L), SELLER_ID))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("Category 99");
        }

        @Test
        void rejectsEditingAPublishedAuction() {
            var auction = draft(NOW.plus(1, ChronoUnit.HOURS));
            ReflectionTestUtils.setField(auction, "status", AuctionStatus.SCHEDULED);
            when(auctionRepository.findById(5L)).thenReturn(Optional.of(auction));

            assertThatThrownBy(() -> service.updateAuction(5L, update(NOW.plus(2, ChronoUnit.HOURS), NOW.plus(1, ChronoUnit.DAYS), null), SELLER_ID))
                    .isInstanceOf(BusinessRuleException.class)
                    .extracting("code").isEqualTo("AUCTION_NOT_EDITABLE");
        }

    }

    /** R32: only an approved seller may create auctions. Checked after finding the seller and before every 422 rule. */
    @Nested
    class SellerApproval {

        @ParameterizedTest
        @EnumSource(value = SellerStatus.class, names = { "NONE", "PENDING", "REJECTED" })
        void refusesAnyoneWhoIsNotAnApprovedSeller(SellerStatus status) {
            var seller = TestUsers.withSellerStatus(new User("Rohan", "rohan@test.dev"), status);
            when(userRepository.findById(SELLER_ID)).thenReturn(Optional.of(seller));

            assertThatThrownBy(() -> service.createAuction(request(NOW.plus(1, ChronoUnit.HOURS), NOW.plus(1, ChronoUnit.DAYS)), SELLER_ID))
                    .isInstanceOf(ForbiddenException.class)
                    .extracting("code").isEqualTo("SELLER_NOT_APPROVED");
            verify(auctionRepository, never()).save(any());
        }

        @Test
        void checksTheSellerStatusBeforeTheTimeWindow() {
            when(userRepository.findById(SELLER_ID)).thenReturn(Optional.of(new User("Rohan", "rohan@test.dev")));

            assertThatThrownBy(() -> service.createAuction(request(NOW.minus(1, ChronoUnit.HOURS), NOW.plus(1, ChronoUnit.DAYS)), SELLER_ID))
                    .isInstanceOf(ForbiddenException.class)
                    .extracting("code").isEqualTo("SELLER_NOT_APPROVED");
        }

        @Test
        void anUnknownSellerIsStillNotFound() {
            when(userRepository.findById(SELLER_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.createAuction(request(NOW.minus(1, ChronoUnit.HOURS), NOW.plus(1, ChronoUnit.DAYS)), SELLER_ID))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    /** R1: only an auction's seller may change it. Ownership is checked after the 404 and before every other rule. */
    @Nested
    class Ownership {

        @Test
        void refusesToPublishSomeoneElsesAuction() {
            var auction = draft(NOW.plus(1, ChronoUnit.HOURS));
            when(auctionRepository.findById(5L)).thenReturn(Optional.of(auction));

            assertThatThrownBy(() -> service.publishAuction(5L, SOMEONE_ELSE_ID))
                    .isInstanceOf(ForbiddenException.class)
                    .extracting("code").isEqualTo("NOT_AUCTION_OWNER");
            assertThat(auction.getStatus()).isEqualTo(AuctionStatus.DRAFT);
        }

        @Test
        void refusesToCancelSomeoneElsesAuction() {
            var auction = draft(NOW.plus(1, ChronoUnit.HOURS));
            when(auctionRepository.findById(5L)).thenReturn(Optional.of(auction));

            assertThatThrownBy(() -> service.cancelAuction(5L, SOMEONE_ELSE_ID))
                    .isInstanceOf(ForbiddenException.class)
                    .extracting("code").isEqualTo("NOT_AUCTION_OWNER");
            assertThat(auction.getStatus()).isEqualTo(AuctionStatus.DRAFT);
        }

        @Test
        void refusesToEditSomeoneElsesAuction() {
            var auction = draft(NOW.plus(1, ChronoUnit.HOURS));
            when(auctionRepository.findById(5L)).thenReturn(Optional.of(auction));

            assertThatThrownBy(() -> service.updateAuction(5L,
                    update(NOW.plus(2, ChronoUnit.HOURS), NOW.plus(3, ChronoUnit.DAYS), null), SOMEONE_ELSE_ID))
                    .isInstanceOf(ForbiddenException.class)
                    .extracting("code").isEqualTo("NOT_AUCTION_OWNER");
            assertThat(auction.getTitle()).isEqualTo("Vintage clock");
        }

        /** Ids aren't ordered by who owns what: a caller with a smaller id than the seller is still someone else. */
        @Test
        void refusesSomeoneElseWhateverTheirIdIs() {
            var auction = draft(NOW.plus(1, ChronoUnit.HOURS));
            ReflectionTestUtils.setField(auction.getSeller(), "id", 9L);
            when(auctionRepository.findById(5L)).thenReturn(Optional.of(auction));

            assertThatThrownBy(() -> service.publishAuction(5L, 2L)).isInstanceOf(ForbiddenException.class);
            assertThatThrownBy(() -> service.cancelAuction(5L, 2L)).isInstanceOf(ForbiddenException.class);
            assertThat(auction.getStatus()).isEqualTo(AuctionStatus.DRAFT);
        }

        @Test
        void checksOwnershipBeforeTheTimeWindow() {
            when(auctionRepository.findById(5L)).thenReturn(Optional.of(draft(NOW.plus(1, ChronoUnit.HOURS))));
            var start = NOW.plus(2, ChronoUnit.HOURS);

            assertThatThrownBy(() -> service.updateAuction(5L, update(start, start, null), SOMEONE_ELSE_ID))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        void checksOwnershipBeforeTheStatusRules() {
            var auction = draft(NOW.plus(1, ChronoUnit.HOURS));
            ReflectionTestUtils.setField(auction, "status", AuctionStatus.CANCELLED);
            when(auctionRepository.findById(5L)).thenReturn(Optional.of(auction));

            assertThatThrownBy(() -> service.publishAuction(5L, SOMEONE_ELSE_ID))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        void anUnknownAuctionIsStillNotFound() {
            when(auctionRepository.findById(5L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.cancelAuction(5L, SOMEONE_ELSE_ID))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    private static UpdateAuctionRequest update(Instant start, Instant end, Long categoryId) {
        return new UpdateAuctionRequest(categoryId, "Pocket watch", "Silver, 1890s", null,
                new BigDecimal("2500.00"), new BigDecimal("100.00"), start, end);
    }

    private static Auction draft(Instant start) {
        var seller = new User("Asha", "asha@test.dev");
        ReflectionTestUtils.setField(seller, "id", SELLER_ID);
        return new Auction(seller, null, "Vintage clock", "Brass, 1920s", null,
                new BigDecimal("1000.00"), new BigDecimal("50.00"), start, start.plus(1, ChronoUnit.DAYS));
    }

    private static CreateAuctionRequest request(Instant start, Instant end) {
        return request(start, end, null);
    }

    private static CreateAuctionRequest request(Instant start, Instant end, Long categoryId) {
        return new CreateAuctionRequest(categoryId, "Vintage clock", "Brass, 1920s", null,
                new BigDecimal("1000.00"), new BigDecimal("50.00"), start, end);
    }
}
