package com.biddly.user;

import java.time.Instant;

import org.springframework.test.util.ReflectionTestUtils;

/**
 * Test users in a given state without going through the seller-approval flow (R32). Tests that only need "someone
 * who may sell" use {@link #approvedSeller}; the seller-approval tests themselves use the real methods.
 */
public final class TestUsers {

    private TestUsers() {
    }

    public static User approvedSeller(String displayName, String email) {
        return withSellerStatus(new User(displayName, email), SellerStatus.APPROVED);
    }

    public static User withSellerStatus(User user, SellerStatus status) {
        ReflectionTestUtils.setField(user, "sellerStatus", status);
        return user;
    }

    public static User withSellerRequestedAt(User user, Instant requestedAt) {
        ReflectionTestUtils.setField(user, "sellerRequestedAt", requestedAt);
        return user;
    }

    public static User admin(String displayName, String email) {
        var user = new User(displayName, email);
        user.makeAdmin();
        return user;
    }
}
