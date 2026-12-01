package com.familyhub.demo.dto;

/**
 * What a sent score did: the player's best after it, whether it beat their old best, and
 * whether that best now tops everyone else in the family (a tie is not a record).
 */
public record GameScoreResult(String game, int score, int best, boolean newBest, boolean familyRecord) {
}
