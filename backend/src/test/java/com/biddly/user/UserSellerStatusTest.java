package com.biddly.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.biddly.common.BusinessRuleException;

/** R32: the seller-status moves on User. Pure unit tests, like the Auction state tests of Challenge 5. */
class UserSellerStatusTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Nested
    class Request {

        @ParameterizedTest
        @EnumSource(value = SellerStatus.class, names = { "NONE", "REJECTED" })
        void becomesPendingAndRemembersWhen(SellerStatus from) {
            var user = user(from);

            user.requestSellerAccess(NOW);

            assertThat(user.getSellerStatus()).isEqualTo(SellerStatus.PENDING);
            assertThat(user.getSellerRequestedAt()).isEqualTo(NOW);
        }

        @Test
        void refusesWhileARequestIsAlreadyPending() {
            var user = user(SellerStatus.PENDING);
            TestUsers.withSellerRequestedAt(user, NOW.minusSeconds(3600));

            assertRefused(() -> user.requestSellerAccess(NOW), "SELLER_REQUEST_ALREADY_PENDING");
            assertThat(user.getSellerRequestedAt()).as("the place in the queue is kept").isEqualTo(NOW.minusSeconds(3600));
        }

        @Test
        void refusesSomeoneWhoIsAlreadyASeller() {
            var user = user(SellerStatus.APPROVED);

            assertRefused(() -> user.requestSellerAccess(NOW), "ALREADY_A_SELLER");
            assertThat(user.getSellerStatus()).isEqualTo(SellerStatus.APPROVED);
        }
    }

    @Nested
    class ApproveAndReject {

        @Test
        void approvesAPendingRequest() {
            var user = user(SellerStatus.PENDING);

            user.approveSeller();

            assertThat(user.getSellerStatus()).isEqualTo(SellerStatus.APPROVED);
        }

        @Test
        void rejectsAPendingRequest() {
            var user = user(SellerStatus.PENDING);

            user.rejectSeller();

            assertThat(user.getSellerStatus()).isEqualTo(SellerStatus.REJECTED);
        }

        @ParameterizedTest
        @EnumSource(value = SellerStatus.class, names = { "NONE", "APPROVED", "REJECTED" })
        void onlyAPendingRequestCanBeApproved(SellerStatus from) {
            var user = user(from);

            assertRefused(user::approveSeller, "SELLER_REQUEST_NOT_PENDING");
            assertThat(user.getSellerStatus()).isEqualTo(from);
        }

        @ParameterizedTest
        @EnumSource(value = SellerStatus.class, names = { "NONE", "APPROVED", "REJECTED" })
        void onlyAPendingRequestCanBeRejected(SellerStatus from) {
            var user = user(from);

            assertRefused(user::rejectSeller, "SELLER_REQUEST_NOT_PENDING");
            assertThat(user.getSellerStatus()).isEqualTo(from);
        }

        /** The whole cycle a user can go through: ask, be rejected, ask again, be approved. */
        @Test
        void aRejectedUserCanAskAgainAndBeApproved() {
            var user = user(SellerStatus.NONE);

            user.requestSellerAccess(NOW);
            user.rejectSeller();
            user.requestSellerAccess(NOW.plusSeconds(60));
            user.approveSeller();

            assertThat(user.getSellerStatus()).isEqualTo(SellerStatus.APPROVED);
            assertThat(user.getSellerRequestedAt()).isEqualTo(NOW.plusSeconds(60));
        }
    }

    /** Admins sell without asking: becoming an admin approves, whatever the status was. */
    @ParameterizedTest
    @EnumSource(SellerStatus.class)
    void anAdminIsAlsoAnApprovedSeller(SellerStatus from) {
        var user = user(from);

        user.makeAdmin();

        assertThat(user.getRole()).isEqualTo(Role.ADMIN);
        assertThat(user.getSellerStatus()).isEqualTo(SellerStatus.APPROVED);
    }

    private static User user(SellerStatus status) {
        return TestUsers.withSellerStatus(new User("Rohan", "rohan@test.dev"), status);
    }

    private static void assertRefused(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo(code);
    }
}
