package com.adityapednekar.pimsync.agent;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Real provider for any OpenAI-compatible chat endpoint (Ollama, OpenAI, Groq,
 * ...). Enabled with app.llm.mode=live. Not exercised by the offline tests.
 *
 * <p>
 * Timeouts are explicit so a hung model cannot block a request thread forever.
 * The read timeout is generous because local models can be slow.
 */
@Component
@ConditionalOnProperty(name = "app.llm.mode", havingValue = "live")
public class OpenAiCompatibleLlmProvider implements LlmProvider {

	private final RestClient restClient;
	private final String model;

	public OpenAiCompatibleLlmProvider(@Value("${app.llm.base-url}") String baseUrl,
			@Value("${app.llm.api-key:}") String apiKey, @Value("${app.llm.model}") String model,
			@Value("${app.llm.connect-timeout-seconds:5}") int connectTimeoutSeconds,
			@Value("${app.llm.read-timeout-seconds:120}") int readTimeoutSeconds) {
		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(Duration.ofSeconds(connectTimeoutSeconds));
		requestFactory.setReadTimeout(Duration.ofSeconds(readTimeoutSeconds));

		RestClient.Builder builder = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory);
		if (!apiKey.isBlank()) {
			builder.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey);
		}
		this.restClient = builder.build();
		this.model = model;
	}

	@Override
	public String complete(String systemPrompt, String userPrompt) {
		Map<String, Object> body = Map.of("model", model, "temperature", 0.2, "messages", List
				.of(Map.of("role", "system", "content", systemPrompt), Map.of("role", "user", "content", userPrompt)));

		JsonNode response = restClient.post().uri("/chat/completions").contentType(MediaType.APPLICATION_JSON)
				.body(body).retrieve().body(JsonNode.class);

		JsonNode content = response == null ? null : response.path("choices").path(0).path("message").path("content");
		if (content == null || content.isMissingNode() || content.asText().isBlank()) {
			throw new IllegalStateException("LLM response had no message content");
		}
		return content.asText();
	}
}