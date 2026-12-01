package com.familyhub.demo.dto;

import java.time.Instant;

/**
 * Handed back by an unlock: the app sends {@code pass} in place of the PIN for the
 * steps that follow, until {@code expiresAt} (five minutes after the unlock).
 *
 * @param pass      stands in for the parent's PIN or app code
 * @param expiresAt when it stops working
 */
public record ParentPassResponse(String pass, Instant expiresAt) {
}
