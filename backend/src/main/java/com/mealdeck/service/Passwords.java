package com.mealdeck.service;

import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** The one rule for new passwords, whoever sets them. */
final class Passwords {

    static final int MIN_LENGTH = 6;
    /** BCrypt only reads this many bytes, and refuses to hash more. */
    static final int MAX_BYTES = 72;

    static void requireValid(String password) {
        if (password == null || password.length() < MIN_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must be at least " + MIN_LENGTH + " characters");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That password is too long. Use at most " + MAX_BYTES + " characters");
        }
    }

    private Passwords() {
    }
}
