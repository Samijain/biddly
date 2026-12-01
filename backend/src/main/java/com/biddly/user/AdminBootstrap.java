package com.biddly.user;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Makes the first admin without any admin password in Git: the account whose email matches
 * {@code BIDDLY_BOOTSTRAP_ADMIN_EMAIL} becomes ADMIN at startup. The person signs up normally first, with their own
 * password or Google, so the only shared secret is "which email", and that isn't a secret.
 *
 * Runs on every start and only ever adds the role; removing the variable doesn't demote anyone.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserRepository userRepository;
    private final String email;

    public AdminBootstrap(UserRepository userRepository, @Value("${biddly.admin.bootstrap-email}") String email) {
        this.userRepository = userRepository;
        this.email = email;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (email == null || email.isBlank()) return;
        userRepository.findByEmailIgnoreCase(email.trim()).ifPresentOrElse(user -> {
            if (user.getRole() == Role.ADMIN && user.getSellerStatus() == SellerStatus.APPROVED) return;
            user.makeAdmin();
            log.info("Made account {} an admin (BIDDLY_BOOTSTRAP_ADMIN_EMAIL)", user.getId());
        }, () -> log.warn("BIDDLY_BOOTSTRAP_ADMIN_EMAIL is set, but no account has that email yet. Sign up, then restart."));
    }
}
