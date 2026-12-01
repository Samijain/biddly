package com.biddly.seller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.biddly.auth.CurrentUser;
import com.biddly.seller.dto.SellerRequestResponse;

/** A signed-in user asks for seller access (US-33). Whose request it is comes from the token, never the body. */
@RestController
public class SellerRequestController {

    private final SellerService sellerService;

    public SellerRequestController(SellerService sellerService) {
        this.sellerService = sellerService;
    }

    @PostMapping("/api/v1/me/seller-request")
    SellerRequestResponse request(@AuthenticationPrincipal Jwt jwt) {
        return sellerService.requestSellerAccess(CurrentUser.id(jwt));
    }
}
