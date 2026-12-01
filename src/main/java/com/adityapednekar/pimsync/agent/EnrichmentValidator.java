package com.adityapednekar.pimsync.agent;

import com.adityapednekar.pimsync.dto.EnrichmentResult;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Checks LLM output against simple, explicit rules. Returns human-readable
 * errors.
 */
@Component
public class EnrichmentValidator {

	static final int MAX_TITLE_LENGTH = 150;
	static final int MIN_DESCRIPTION_LENGTH = 40;
	static final int MAX_DESCRIPTION_LENGTH = 2000;
	static final int MIN_TAGS = 2;
	static final int MAX_TAGS = 8;
	static final int MAX_TAG_LENGTH = 50;
	static final int MAX_ATTRIBUTES = 50;
	static final int MAX_ATTRIBUTE_KEY_LENGTH = 100;
	static final int MAX_ATTRIBUTE_VALUE_LENGTH = 255; // matches the database column

	private static final Pattern HTML_TAG = Pattern.compile("<[^>]+>");

	public List<String> validate(EnrichmentResult result) {
		List<String> errors = new ArrayList<>();
		if (result == null) {
			errors.add("Result is empty.");
			return errors;
		}

		String title = result.title();
		if (title == null || title.isBlank()) {
			errors.add("title must not be blank.");
		} else if (title.length() > MAX_TITLE_LENGTH) {
			errors.add("title must be at most " + MAX_TITLE_LENGTH + " characters.");
		} else if (containsHtml(title)) {
			errors.add("title must be plain text without HTML tags.");
		}

		String description = result.description();
		if (description == null || description.isBlank()) {
			errors.add("description must not be blank.");
		} else if (description.length() < MIN_DESCRIPTION_LENGTH) {
			errors.add("description is too short: needs at least " + MIN_DESCRIPTION_LENGTH + " characters.");
		} else if (description.length() > MAX_DESCRIPTION_LENGTH) {
			errors.add("description must be at most " + MAX_DESCRIPTION_LENGTH + " characters.");
		} else if (containsHtml(description)) {
			errors.add("description must be plain text without HTML tags.");
		}

		List<String> tags = result.tags();
		if (tags == null || tags.size() < MIN_TAGS || tags.size() > MAX_TAGS) {
			errors.add("tags must contain between " + MIN_TAGS + " and " + MAX_TAGS + " items.");
		} else if (tags.stream().anyMatch(t -> t == null || t.isBlank())) {
			errors.add("tags must not contain blank items.");
		} else if (tags.stream().anyMatch(t -> t.length() > MAX_TAG_LENGTH)) {
			errors.add("each tag must be at most " + MAX_TAG_LENGTH + " characters.");
		} else if (tags.stream().anyMatch(EnrichmentValidator::containsHtml)) {
			errors.add("tags must be plain text without HTML tags.");
		}

		Map<String, String> attributes = result.attributes();
		if (attributes == null) {
			errors.add("attributes must be an object (use {} if there are none).");
		} else {
			if (attributes.size() > MAX_ATTRIBUTES) {
				errors.add("attributes must contain at most " + MAX_ATTRIBUTES + " entries.");
			}
			boolean badEntry = attributes.entrySet().stream()
					.anyMatch(e -> e.getKey() == null || e.getKey().isBlank()
							|| e.getKey().length() > MAX_ATTRIBUTE_KEY_LENGTH || e.getValue() == null
							|| e.getValue().isBlank() || e.getValue().length() > MAX_ATTRIBUTE_VALUE_LENGTH
							|| containsHtml(e.getKey()) || containsHtml(e.getValue()));
			if (badEntry) {
				errors.add("attribute keys must be 1-" + MAX_ATTRIBUTE_KEY_LENGTH + " characters and values 1-"
						+ MAX_ATTRIBUTE_VALUE_LENGTH + " characters of plain text.");
			}
		}
		return errors;
	}

	private static boolean containsHtml(String text) {
		return text != null && HTML_TAG.matcher(text).find();
	}
}