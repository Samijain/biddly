package com.biddly.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** The first admin comes from an email in the environment, never from a password in Git. */
class AdminBootstrapTest {

    private final UserRepository userRepository = mock(UserRepository.class);

    @Test
    void makesTheAccountWithThatEmailAnAdmin() {
        var asha = new User("Asha", "asha@test.dev");
        when(userRepository.findByEmailIgnoreCase("asha@test.dev")).thenReturn(Optional.of(asha));

        new AdminBootstrap(userRepository, "  asha@test.dev ").run(null);

        assertThat(asha.getRole()).isEqualTo(Role.ADMIN);
        assertThat(asha.getSellerStatus()).isEqualTo(SellerStatus.APPROVED);
    }

    /** An admin promoted before admins could sell by default catches up on the next start. */
    @Test
    void anExistingAdminWhoCannotSellYetIsApproved() {
        var asha = TestUsers.withSellerStatus(new User("Asha", "asha@test.dev"), SellerStatus.NONE);
        ReflectionTestUtils.setField(asha, "role", Role.ADMIN);
        when(userRepository.findByEmailIgnoreCase("asha@test.dev")).thenReturn(Optional.of(asha));

        new AdminBootstrap(userRepository, "asha@test.dev").run(null);

        assertThat(asha.getSellerStatus()).isEqualTo(SellerStatus.APPROVED);
    }

    @Test
    void doesNothingWhenNoEmailIsSet() {
        new AdminBootstrap(userRepository, "").run(null);

        verifyNoInteractions(userRepository);
    }

    @Test
    void doesNothingWhenNobodyHasThatEmailYet() {
        when(userRepository.findByEmailIgnoreCase("nobody@test.dev")).thenReturn(Optional.empty());

        new AdminBootstrap(userRepository, "nobody@test.dev").run(null);
    }
}
