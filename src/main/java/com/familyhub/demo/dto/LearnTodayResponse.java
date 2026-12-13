package com.familyhub.demo.dto;

import java.util.UUID;

/**
 * A member's Learn time today: minutes used (a session stopped early counts the minutes
 * it ran, rounded up; a running one holds all of its minutes) and their daily limit, or
 * null when they have none (parents, or the limit switched off).
 */
public record LearnTodayResponse(UUID memberId, String memberName, int usedMinutes, Integer limitMinutes) {
}
