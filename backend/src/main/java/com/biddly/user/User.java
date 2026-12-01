package com.biddly.user;

import java.time.Instant;

import com.biddly.common.BusinessRuleException;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A Biddly account. The table is named "users" because "user" is a reserved word in PostgreSQL.
 * The password hash is null for the seeded demo users, and later for Google-only accounts (11d).
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String displayName;

    @Column(nullable = false)
    private String email;

    @Column
    private String passwordHash;

    /** Google's account ID ({@code sub}) for accounts made by Google sign-in (11d), otherwise null. */
    @Column
    private String googleSubject;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role = Role.USER;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status = UserStatus.ACTIVE;

    /** R32: only APPROVED users may create auctions. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SellerStatus sellerStatus = SellerStatus.NONE;

    /** When the user last asked for seller access; the admin queue is oldest first. */
    @Column
    private Instant sellerRequestedAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    protected User() {
    }

    /** A user without a password, as in the seed data and tests that don't need sign-in. */
    public User(String displayName, String email) {
        this(displayName, email, null);
    }

    /** A registered account (Challenge 11a). Takes the BCrypt hash, never the password itself. */
    public User(String displayName, String email, String passwordHash) {
        this.displayName = displayName;
        this.email = email;
        this.passwordHash = passwordHash;
    }

    /** An account created by its first Google sign-in (11d): no password, found later by Google's {@code sub}. */
    public static User fromGoogle(String displayName, String email, String googleSubject) {
        var user = new User(displayName, email, null);
        user.googleSubject = googleSubject;
        return user;
    }

    public Long getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getGoogleSubject() {
        return googleSubject;
    }

    public Role getRole() {
        return role;
    }

    public UserStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public SellerStatus getSellerStatus() {
        return sellerStatus;
    }

    public Instant getSellerRequestedAt() {
        return sellerRequestedAt;
    }

    /**
     * An admin is also an approved seller (R32), so createAuction keeps its one rule: only APPROVED sells. The new
     * role reaches the server with the next access token; the seller status works on the next request.
     */
    public void makeAdmin() {
        role = Role.ADMIN;
        sellerStatus = SellerStatus.APPROVED;
    }

    /**
     * CHALLENGE 11e - see docs/CHALLENGES.md. The user asks to become a seller (R32, US-33).
     *   1. status is PENDING            -> BusinessRuleException("SELLER_REQUEST_ALREADY_PENDING", ...)
     *   2. status is APPROVED           -> BusinessRuleException("ALREADY_A_SELLER", ...)
     *   3. otherwise (NONE or REJECTED) -> status becomes PENDING, and sellerRequestedAt becomes now
     */
    public void requestSellerAccess(Instant now) {
        if(sellerStatus.equals(SellerStatus.PENDING))
            throw new BusinessRuleException("SELLER_REQUEST_ALREADY_PENDING"," Seller request is already pending.");
        else if(sellerStatus.equals(SellerStatus.APPROVED))
            throw new BusinessRuleException("ALREADY_A_SELLER"," User is already a seller.");
        else{
            sellerRequestedAt = now;
            sellerStatus = SellerStatus.PENDING;
        }
    }

    /**
     * CHALLENGE 11e - an admin says yes (R32, US-43).
     *   1. status is not PENDING        -> BusinessRuleException("SELLER_REQUEST_NOT_PENDING", ...)
     *   2. otherwise                    -> status becomes APPROVED
     */
    public void approveSeller() {
        if(!sellerStatus.equals(SellerStatus.PENDING))
            throw new BusinessRuleException("SELLER_REQUEST_NOT_PENDING","Seller request is not pending");
        sellerStatus = SellerStatus.APPROVED;
    }

    /**
     * CHALLENGE 11e - an admin says no (R32, US-43). The user may ask again later.
     *   1. status is not PENDING        -> BusinessRuleException("SELLER_REQUEST_NOT_PENDING", ...)
     *   2. otherwise                    -> status becomes REJECTED
     */
    public void rejectSeller() {
        if(!sellerStatus.equals(SellerStatus.PENDING))
            throw new BusinessRuleException("SELLER_REQUEST_NOT_PENDING","Seller request is not pending");
        sellerStatus = SellerStatus.REJECTED;
    }
}
