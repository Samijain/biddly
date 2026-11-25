package com.biddly.bid;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.biddly.bid.dto.MyBidResponse;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface BidRepository extends JpaRepository<Bid, Long> {

    /** Newest first (US-04). The bidder is fetched in the same query to avoid N+1. */
    @EntityGraph(attributePaths = "bidder")
    List<Bid> findByAuctionIdOrderByPlacedAtDescIdDesc(Long auctionId);

    /** The bid an earlier request with this key placed, if any (Challenge 10). Keys are unique per bidder. */
    Optional<Bid> findByBidderIdAndIdempotencyKey(Long bidderId, UUID idempotencyKey);

    @Query("""
        select new com.biddly.bid.dto.MyBidResponse(
            a.id,
            a.title,
            a.status,
            a.endTime,
            a.currentPrice,
            max(b.amount),
            max(b.placedAt),
            case when lb.id = :bidderId then true else false end)
        from Bid b
        join b.auction a
        left join a.leadingBidder lb
        where b.bidder.id = :bidderId
        group by a.id, a.title, a.status, a.endTime, a.currentPrice, lb.id
        order by max(b.placedAt) desc""")
    List<MyBidResponse> findMyBids(Long bidderId);
}
