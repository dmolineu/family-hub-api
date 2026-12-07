package com.familyhub.demo.model;

/** Where a member's ad-hoc point request stands. */
public enum PointRequestStatus {
    /** Waiting for a parent to decide. */
    PENDING,
    /** A parent approved it and the points were awarded. */
    APPROVED,
    /** A parent said no; no points were awarded. */
    DECLINED,
    /** The member took it back before anyone decided. */
    CANCELLED
}
