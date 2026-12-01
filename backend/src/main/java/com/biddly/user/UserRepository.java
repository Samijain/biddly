package com.biddly.user;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {

    /** Compares with lower() on both sides, like the uq_users_email_lower index (R27). */
    boolean existsByEmailIgnoreCase(String email);

    Optional<User> findByEmailIgnoreCase(String email);

    /** The account a Google sign-in belongs to (R30). Google's {@code sub} never changes; the email can. */
    Optional<User> findByGoogleSubject(String googleSubject);

    /** The admin's queue (US-43): pending requests, the one waiting longest first. */
    List<User> findBySellerStatusOrderBySellerRequestedAtAscIdAsc(SellerStatus sellerStatus);
}
