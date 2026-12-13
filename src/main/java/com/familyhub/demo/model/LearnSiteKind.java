package com.familyhub.demo.model;

/**
 * How a Learn site opens. Only LINK is built (phase 1); the others are kept so a later
 * phase adds rows, not a schema change.
 */
public enum LearnSiteKind {
    /** The real site, in its own window on the wall or a new tab elsewhere. */
    LINK,
    /** Shown inside the Hub, for a site that allows framing (a self-hosted one, say). */
    FRAME,
    /** A screen of the Hub's own. */
    NATIVE
}
