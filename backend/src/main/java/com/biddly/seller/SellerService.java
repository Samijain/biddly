package com.biddly.seller;

import java.time.Clock;
import java.util.List;

import com.biddly.common.ResourceNotFoundException;
import com.biddly.user.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.biddly.seller.dto.SellerRequestResponse;
import com.biddly.user.SellerStatus;
import com.biddly.user.UserRepository;

/**
 * Seller approval (R32). The rules about which status may move where live on {@code User}; this service finds the
 * user, asks the entity to move, and returns the result. JPA saves the change when the transaction commits.
 *
 * Who may call what is decided before this runs: any signed-in user may request (their own id comes from the
 * token), and SecurityConfig lets only ADMIN reach the approve and reject endpoints.
 */
@Service
@Transactional(readOnly = true)
public class SellerService {

    private final UserRepository userRepository;
    private final Clock clock;

    public SellerService(UserRepository userRepository, Clock clock) {
        this.userRepository = userRepository;
        this.clock = clock;
    }

    /** Ready for you: the admin's queue, oldest request first (US-43). */
    public List<SellerRequestResponse> listPendingRequests() {
        return userRepository.findBySellerStatusOrderBySellerRequestedAtAscIdAsc(SellerStatus.PENDING).stream()
                .map(SellerRequestResponse::from)
                .toList();
    }

    /**
     * CHALLENGE 11e: the signed-in user asks for seller access (US-33).
     *   1. find the user; unknown id   -> ResourceNotFoundException("User", userId)
     *   2. user.requestSellerAccess(clock.instant())
     *   3. return SellerRequestResponse.from(user)
     */
    @Transactional
    public SellerRequestResponse requestSellerAccess(Long userId) {
        User user = userRepository. findById(userId).orElseThrow(() ->  new ResourceNotFoundException("User",userId));
        user.requestSellerAccess(clock.instant());
        return SellerRequestResponse.from(user);
    }

    /**
     * CHALLENGE 11e: an admin approves a pending request (US-43).
     *   1. find the user; unknown id   -> ResourceNotFoundException("User", userId)
     *   2. user.approveSeller()
     *   3. return SellerRequestResponse.from(user)
     */
    @Transactional
    public SellerRequestResponse approve(Long userId) {
        User user = userRepository.findById(userId).orElseThrow(() ->  new ResourceNotFoundException("User",userId));
        user.approveSeller();
        return SellerRequestResponse.from(user);
    }

    /**
     * CHALLENGE 11e: an admin rejects a pending request (US-43). The same three steps, with user.rejectSeller().
     */
    @Transactional
    public SellerRequestResponse reject(Long userId) {
        User user = userRepository.findById(userId).orElseThrow(() ->  new ResourceNotFoundException("User",userId));
        user.rejectSeller();
        return SellerRequestResponse.from(user);
    }
}
