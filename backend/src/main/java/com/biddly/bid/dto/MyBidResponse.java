package com.biddly.bid.dto;

import java.math.BigDecimal;
import java.time.Instant;

import com.biddly.auction.AuctionStatus;

/**
 * One row of "My bids" (US-24): an auction the signed-in user has bid on, with their own part in it.
 *
 * @param myHighestBid the highest amount this user bid on the auction
 * @param myLastBidAt  when this user last bid on it; the list is sorted by this, newest first
 * @param leading      this user is the auction's leading bidder (for a COMPLETED auction: they won)
 */
public record MyBidResponse(
        Long auctionId,
        String title,
        AuctionStatus status,
        Instant endTime,
        BigDecimal currentPrice,
        BigDecimal myHighestBid,
        Instant myLastBidAt,
        boolean leading) {
}
