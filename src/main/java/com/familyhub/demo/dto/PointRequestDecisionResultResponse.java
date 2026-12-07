package com.familyhub.demo.dto;

/** How many point requests were approved and declined in one decision call. */
public record PointRequestDecisionResultResponse(int approved, int declined) {}
