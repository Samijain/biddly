package com.biddly.auction;

import java.net.URI;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.biddly.auction.dto.AuctionResponse;
import com.biddly.auction.dto.CreateAuctionRequest;
import com.biddly.auction.dto.UpdateAuctionRequest;
import com.biddly.auth.CurrentUser;
import com.biddly.common.PageResponse;

import jakarta.validation.Valid;

/**
 * Controllers translate HTTP to service calls. Business rules never live here.
 * The write endpoints need an access token (SecurityConfig); the caller's id comes from it, never from the body.
 */
@RestController
@RequestMapping("/api/v1/auctions")
public class AuctionController {

    private final AuctionService auctionService;

    public AuctionController(AuctionService auctionService) {
        this.auctionService = auctionService;
    }

    @GetMapping
    PageResponse<AuctionResponse> list(
            @RequestParam(defaultValue = "ACTIVE") AuctionStatus status,
            @PageableDefault(size = 20, sort = "endTime", direction = Sort.Direction.ASC) Pageable pageable) {
        return auctionService.listByStatus(status, pageable);
    }

    /** Public, but a token is still read when one is sent: the seller and admins may see a draft (R33). */
    @GetMapping("/{auctionId}")
    AuctionResponse get(@PathVariable Long auctionId, @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) {
            return auctionService.getById(auctionId, null, false);
        }
        return auctionService.getById(auctionId, CurrentUser.id(jwt), CurrentUser.isAdmin(jwt));
    }

    @PostMapping
    ResponseEntity<AuctionResponse> create(@Valid @RequestBody CreateAuctionRequest request, @AuthenticationPrincipal Jwt jwt) {
        var created = auctionService.createAuction(request, CurrentUser.id(jwt));
        return ResponseEntity.created(URI.create("/api/v1/auctions/" + created.id())).body(created);
    }

    /** PUT replaces all editable fields of a draft. Status is never part of the body; see publish and cancel. */
    @PutMapping("/{auctionId}")
    AuctionResponse update(@PathVariable Long auctionId, @Valid @RequestBody UpdateAuctionRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return auctionService.updateAuction(auctionId, request, CurrentUser.id(jwt));
    }

    /** POST, not PUT/PATCH: the client asks for an action and the server decides the resulting status. */
    @PostMapping("/{auctionId}/publish")
    AuctionResponse publish(@PathVariable Long auctionId, @AuthenticationPrincipal Jwt jwt) {
        return auctionService.publishAuction(auctionId, CurrentUser.id(jwt));
    }

    @PostMapping("/{auctionId}/cancel")
    AuctionResponse cancel(@PathVariable Long auctionId, @AuthenticationPrincipal Jwt jwt) {
        return auctionService.cancelAuction(auctionId, CurrentUser.id(jwt));
    }
}
