package com.biddly.bid.dto;

import java.math.BigDecimal;

import com.biddly.common.WholeRupees;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

/**
 * Body of POST /api/v1/auctions/{auctionId}/bids. Bean Validation checks the shape only; whether the amount
 * is high enough depends on the auction, so that rule lives in Auction.acceptBid.
 *
 * There is no bidderId: the bidder is the signed-in user (R29). A bidderId sent anyway is ignored.
 */
public record PlaceBidRequest(
        @NotNull @DecimalMin("1") @Digits(integer = 10, fraction = 2) @WholeRupees BigDecimal amount) {
}
