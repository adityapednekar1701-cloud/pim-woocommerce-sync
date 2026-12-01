package com.adityapednekar.pimsync.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.Map;

/** Structured output expected from the LLM. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EnrichmentResult(String title, String description, List<String> tags, Map<String, String> attributes) {
}
