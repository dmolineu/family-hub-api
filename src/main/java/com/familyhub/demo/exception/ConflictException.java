package com.familyhub.demo.exception;

import java.util.Optional;

/**
 * A request that clashes with the current state (409). Some carry a machine-readable
 * code the app acts on, such as {@link #KID_LIMIT}.
 */
public class ConflictException extends RuntimeException {

    /**
     * A kids' limit for games said no (chores first, the daily cap or the allowed hours);
     * a parent's PIN can let the kid play anyway (user, 2026-12-10).
     */
    public static final String KID_LIMIT = "KID_LIMIT";

    private final String code;

    /** A conflict with no code. */
    public ConflictException(String message) {
        this(message, null);
    }

    /** A conflict with a code the app acts on; {@code code} may be null. */
    public ConflictException(String message, String code) {
        super(message);
        this.code = code;
    }

    /** The machine-readable reason, when there is one. */
    public Optional<String> getCode() {
        return Optional.ofNullable(code);
    }
}
