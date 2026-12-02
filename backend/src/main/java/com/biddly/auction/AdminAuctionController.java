package com.biddly.auction;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.biddly.auction.dto.AuctionResponse;

/** Every auction for admins (R35). SecurityConfig lets only ADMIN reach /api/v1/admin/**. */
@RestController
public class AdminAuctionController {

    private final AuctionService auctionService;

    public AdminAuctionController(AuctionService auctionService) {
        this.auctionService = auctionService;
    }

    @GetMapping("/api/v1/admin/auctions")
    List<AuctionResponse> allAuctions() {
        return auctionService.listAll();
    }
}
