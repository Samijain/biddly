package com.biddly.user;

import java.time.Instant;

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
}
