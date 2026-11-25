package com.biddly.bid;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.biddly.auth.CurrentUser;
import com.biddly.bid.dto.MyBidResponse;

/** "/me" endpoints answer for the signed-in user only, so there's no user id in the URL to tamper with. */
@RestController
public class MyBidsController {

    private final BidService bidService;

    public MyBidsController(BidService bidService) {
        this.bidService = bidService;
    }

    @GetMapping("/api/v1/me/bids")
    List<MyBidResponse> myBids(@AuthenticationPrincipal Jwt jwt) {
        return bidService.listMyBids(CurrentUser.id(jwt));
    }
}
