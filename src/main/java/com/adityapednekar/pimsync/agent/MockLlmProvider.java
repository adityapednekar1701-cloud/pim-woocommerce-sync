package com.adityapednekar.pimsync.agent;

import com.adityapednekar.pimsync.dto.EnrichmentResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Offline stand-in for a real model (the default). Needs no network or API key.
 *
 * <p>For demo purposes it simulates a bad first answer: when the prompt contains a SKU
 * starting with "DEMO-" and carries no validation feedback yet, it returns a description
 * that is too short. The agent then self-corrects on the second attempt.
 * This is simulated behaviour, not real model output.
 */
@Component
@ConditionalOnProperty(name = "app.llm.mode", havingValue = "mock", matchIfMissing = true)
public class MockLlmProvider implements LlmProvider {

    private final ObjectMapper objectMapper;

    public MockLlmProvider(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public String complete(String systemPrompt, String userPrompt) {
        String sku = lineValue(userPrompt, "SKU");
        String name = lineValue(userPrompt, "Name");
        String description = lineValue(userPrompt, "Description");
        String attributesLine = lineValue(userPrompt, "Attributes");

        boolean hasFeedback = userPrompt.contains(EnrichmentAgent.FEEDBACK_MARKER);
        boolean simulateBadFirstAttempt = sku.startsWith("DEMO-") && !hasFeedback;

        String title = titleCase(name);
        String body = simulateBadFirstAttempt
                ? "Nice product."
                : title + ": " + (description.isBlank() ? "a well made product for everyday use" : description)
                  + ". Designed for quality, comfort and long lasting performance.";

        EnrichmentResult result = new EnrichmentResult(title, body, tagsFrom(name), attributesFrom(attributesLine));
        try {
            return objectMapper.writeValueAsString(result);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Mock LLM could not serialise its answer", e);
        }
    }

    private static String lineValue(String prompt, String key) {
        for (String line : prompt.split("\n")) {
            if (line.startsWith(key + ":")) {
                return line.substring(key.length() + 1).trim();
            }
        }
        return "";
    }

    private static String titleCase(String text) {
        return Arrays.stream(text.trim().split("\\s+"))
                .filter(w -> !w.isBlank())
                .map(w -> w.substring(0, 1).toUpperCase(Locale.ROOT) + w.substring(1).toLowerCase(Locale.ROOT))
                .reduce((a, b) -> a + " " + b)
                .orElse(text);
    }

    private static List<String> tagsFrom(String name) {
        Set<String> tags = new LinkedHashSet<>();
        for (String word : name.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (word.length() > 2) {
                tags.add(word);
            }
        }
        tags.add("new");
        return tags.stream().limit(5).toList();
    }

    private static Map<String, String> attributesFrom(String line) {
        Map<String, String> attributes = new LinkedHashMap<>();
        if (line.isBlank()) {
            return attributes;
        }
        for (String pair : line.split(";")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2 && !kv[0].isBlank() && !kv[1].isBlank()) {
                attributes.put(kv[0].trim().toLowerCase(Locale.ROOT), kv[1].trim());
            }
        }
        return attributes;
    }
}
