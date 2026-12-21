package com.tang.wcg.opsdeck.system.auth;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Pbkdf2Sm3PasswordEncoderTest {

    private final Pbkdf2Sm3PasswordEncoder encoder = new Pbkdf2Sm3PasswordEncoder();

    @Test
    void encodes_with_algorithm_prefix_and_matches() {
        String hash = encoder.encode("Admin@123");

        assertTrue(hash.startsWith("{pbkdf2-sm3}$100000$"));
        assertTrue(encoder.matches("Admin@123", hash));
        assertFalse(encoder.matches("wrong", hash));
    }

    @Test
    void same_password_gets_different_salt() {
        assertNotEquals(encoder.encode("Admin@123"), encoder.encode("Admin@123"));
    }

    @Test
    void malformed_hash_returns_false_instead_of_throwing() {
        assertFalse(encoder.matches("x", "not-a-hash"));
    }
}