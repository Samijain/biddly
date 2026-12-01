package com.biddly.user;

/** Whether a user may create auctions (R32). Bidding needs no approval. */
public enum SellerStatus {
    /** Never asked. */
    NONE,
    /** Asked, waiting for an admin. */
    PENDING,
    /** May create auctions. */
    APPROVED,
    /** An admin said no. The user may ask again. */
    REJECTED
}
