package com.biddly.seller.dto;

import java.time.Instant;

import com.biddly.user.SellerStatus;
import com.biddly.user.User;

/** One user's seller status: for the user themselves, and for the admin's queue. */
public record SellerRequestResponse(Long userId, String displayName, String email, SellerStatus sellerStatus,
        Instant requestedAt) {

    public static SellerRequestResponse from(User user) {
        return new SellerRequestResponse(user.getId(), user.getDisplayName(), user.getEmail(), user.getSellerStatus(),
                user.getSellerRequestedAt());
    }
}
