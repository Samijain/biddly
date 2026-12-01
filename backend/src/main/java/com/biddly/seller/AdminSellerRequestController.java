package com.biddly.seller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.biddly.seller.dto.SellerRequestResponse;

/** The admin's side of seller approval (US-43). SecurityConfig lets only ADMIN reach /api/v1/admin/**. */
@RestController
@RequestMapping("/api/v1/admin/seller-requests")
public class AdminSellerRequestController {

    private final SellerService sellerService;

    public AdminSellerRequestController(SellerService sellerService) {
        this.sellerService = sellerService;
    }

    @GetMapping
    List<SellerRequestResponse> pending() {
        return sellerService.listPendingRequests();
    }

    @PostMapping("/{userId}/approve")
    SellerRequestResponse approve(@PathVariable Long userId) {
        return sellerService.approve(userId);
    }

    @PostMapping("/{userId}/reject")
    SellerRequestResponse reject(@PathVariable Long userId) {
        return sellerService.reject(userId);
    }
}
