package com.familyhub.demo.autodraft;

import java.util.List;

/**
 * What applying wrote.
 *
 * @param added   day indexes that got their dinner
 * @param skipped day indexes that had a dinner by then, left as they were
 */
public record AutoDraftApplyResult(List<Integer> added, List<Integer> skipped) {
}
