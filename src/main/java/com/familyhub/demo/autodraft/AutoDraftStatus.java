package com.familyhub.demo.autodraft;

/**
 * Whether Auto-Draft can run.
 *
 * @param reason why not, for the wall; "" when available
 */
public record AutoDraftStatus(boolean available, String reason) {
}
