package com.adityapednekar.pimsync.agent;

import com.adityapednekar.pimsync.dto.EnrichmentResult;

import java.util.List;

/**
 * What the agent produced.
 *
 * @param usedFallback true when every attempt failed and the original data was returned instead
 * @param lastErrors   validation or parsing errors from the final failed attempt (empty on success)
 */
public record EnrichmentOutcome(EnrichmentResult result, int attempts, boolean usedFallback, List<String> lastErrors) {
}
