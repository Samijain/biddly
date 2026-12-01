package com.biddly.auth;

import com.biddly.common.ConflictException;
import com.biddly.common.ForbiddenException;
import com.biddly.user.User;
import com.biddly.user.UserStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.biddly.user.UserRepository;

import java.util.Locale;

/** Sign in with Google (US-32). The session is the same as for a password sign-in: {@link SessionService#issue}. */
@Service
public class GoogleSignInService {

    private final GoogleTokenVerifier verifier;
    private final UserRepository userRepository;
    private final SessionService sessionService;

    public GoogleSignInService(GoogleTokenVerifier verifier, UserRepository userRepository, SessionService sessionService) {
        this.verifier = verifier;
        this.userRepository = userRepository;
        this.sessionService = sessionService;
    }

    /**
     * CHALLENGE 11d: the account rules (R30, R31).
     *
     * <ol>
     *   <li>{@code verifier.verify(idToken)}: a bad token never gets past this line.</li>
     *   <li><b>An account has this Google {@code sub}:</b> that's the user, even if their Google email has changed
     *       since. A {@code SUSPENDED} account gets 403 {@code ACCOUNT_SUSPENDED}, as with a password.</li>
     *   <li><b>No account has this {@code sub}, but one has this email</b> (any letter case): refuse with
     *       409 {@code ACCOUNT_EXISTS}, "This email already has an account. Sign in with your password." Never
     *       link or sign in to that account (R31).</li>
     *   <li><b>Neither:</b> create the account with {@code User.fromGoogle(name, email, sub)}: the name trimmed and
     *       the email in lower case, as in registration. It has no password and the role {@code USER}.</li>
     *   <li>{@code return sessionService.issue(user)}.</li>
     * </ol>
     */
    @Transactional
    public IssuedSession signIn(String idToken) {
        GoogleIdentity identity = verifier.verify(idToken);

        User user = userRepository.findByGoogleSubject(identity.subject()).orElse(null);
        if (user == null) {
            if (userRepository.existsByEmailIgnoreCase(identity.email()))
                throw new ConflictException("ACCOUNT_EXISTS", "This email already has an account. Sign in with your password.");
            user = userRepository.save(User.fromGoogle(
                    identity.name().trim(), identity.email().toLowerCase(Locale.ROOT), identity.subject()));
        }

        if (user.getStatus() == UserStatus.SUSPENDED)
            throw new ForbiddenException("ACCOUNT_SUSPENDED", "Your account has been suspended");

        return sessionService.issue(user);
    }
}
