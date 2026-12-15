package com.familyhub.demo.exception;

import org.springframework.security.access.AccessDeniedException;

/**
 * A step that wants a PIN typed just now: there was no pass, or it came from a trusted
 * phone. The app knows it by {@link #CODE}, asks for the PIN and tries the step again.
 */
public class PinRequiredException extends AccessDeniedException {
    /** The reason code sent to the app. */
    public static final String CODE = "PIN_REQUIRED";

    /** Says that this step needs a parent's PIN. */
    public PinRequiredException() {
        super("A parent's PIN is required for this.");
    }
}
