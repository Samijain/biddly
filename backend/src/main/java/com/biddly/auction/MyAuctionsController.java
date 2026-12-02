package com.biddly.auction;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.biddly.auction.dto.AuctionResponse;
import com.biddly.auth.CurrentUser;

/** "/me" endpoints answer for the signed-in user only, so there's no seller id in the URL to tamper with. */
@RestController
public class MyAuctionsController {

    private final AuctionService auctionService;

    public MyAuctionsController(AuctionService auctionService) {
        this.auctionService = auctionService;
    }

    @GetMapping("/api/v1/me/auctions")
    List<AuctionResponse> myAuctions(@AuthenticationPrincipal Jwt jwt) {
        return auctionService.listMine(CurrentUser.id(jwt));
    }
}
