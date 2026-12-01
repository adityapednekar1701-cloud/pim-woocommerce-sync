package com.adityapednekar.pimsync.integration.woocommerce;

import com.adityapednekar.pimsync.dto.WooCommerceProductPayload;
import com.adityapednekar.pimsync.dto.WooCommerceProductResponse;
import com.adityapednekar.pimsync.exception.WooCommerceException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Real WooCommerce REST v3 client (app.wc.mode=http). Uses HTTP Basic Auth with
 * the consumer key and secret, and retries 429 / 5xx / network errors with
 * exponential backoff. Every failure surfaces as a WooCommerceException with a
 * generic message; details (URLs, response text) go to the log only.
 *
 * <p>
 * Basic Auth with consumer key/secret is only accepted by WooCommerce over
 * HTTPS. Plain http is meant for local WireMock tests.
 *
 * <p>
 * Not exercised against a live store yet; point the tests at WireMock first.
 */
@Component
@ConditionalOnProperty(name = "app.wc.mode", havingValue = "http")
public class HttpWooCommerceClient implements WooCommerceClient {

	private static final Logger log = LoggerFactory.getLogger(HttpWooCommerceClient.class);
	private static final String PRODUCTS = "/wp-json/wc/v3/products";

	private final RestClient restClient;
	private final int maxRetries;

	public HttpWooCommerceClient(@Value("${app.wc.base-url}") String baseUrl,
			@Value("${app.wc.consumer-key}") String consumerKey,
			@Value("${app.wc.consumer-secret}") String consumerSecret, @Value("${app.wc.max-retries:3}") int maxRetries,
			@Value("${app.wc.connect-timeout-seconds:5}") int connectTimeoutSeconds,
			@Value("${app.wc.read-timeout-seconds:30}") int readTimeoutSeconds) {
		if (baseUrl.startsWith("http://") && !baseUrl.contains("localhost") && !baseUrl.contains("127.0.0.1")) {
			log.warn("WooCommerce base URL is not HTTPS: Basic Auth credentials would be sent unencrypted "
					+ "and WooCommerce normally rejects them over plain HTTP");
		}
		String credentials = Base64.getEncoder()
				.encodeToString((consumerKey + ":" + consumerSecret).getBytes(StandardCharsets.UTF_8));

		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(Duration.ofSeconds(connectTimeoutSeconds));
		requestFactory.setReadTimeout(Duration.ofSeconds(readTimeoutSeconds));

		this.restClient = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory)
				.defaultHeader(HttpHeaders.AUTHORIZATION, "Basic " + credentials).build();
		this.maxRetries = maxRetries;
	}

	@Override
	public Optional<WooCommerceProductResponse> findBySku(String sku) {
		WooCommerceProductResponse[] found = withRetry("find by sku", () -> restClient.get()
				.uri(PRODUCTS + "?sku={sku}", sku).retrieve().body(WooCommerceProductResponse[].class));
		return found == null || found.length == 0 ? Optional.empty() : Optional.of(found[0]);
	}

	@Override
	public WooCommerceProductResponse createProduct(WooCommerceProductPayload payload) {
		return withRetry("create product", () -> restClient.post().uri(PRODUCTS).contentType(MediaType.APPLICATION_JSON)
				.body(payload).retrieve().body(WooCommerceProductResponse.class));
	}

	@Override
	public WooCommerceProductResponse updateProduct(long wcId, WooCommerceProductPayload payload) {
		return withRetry("update product",
				() -> restClient.put().uri(PRODUCTS + "/{id}", wcId).contentType(MediaType.APPLICATION_JSON)
						.body(payload).retrieve().body(WooCommerceProductResponse.class));
	}

	private <T> T withRetry(String operation, Supplier<T> call) {
		int attempt = 0;
		while (true) {
			attempt++;
			try {
				return call.get();
			} catch (RestClientResponseException e) {
				int status = e.getStatusCode().value();
				boolean retryable = status == 429 || status >= 500;
				if (!retryable || attempt > maxRetries) {
					throw new WooCommerceException(operation + " failed with HTTP " + status, status, e);
				}
				log.warn("WooCommerce {} returned {} (attempt {}), retrying", operation, status, attempt);
			} catch (ResourceAccessException e) {
				log.warn("WooCommerce {} network error (attempt {}): {}", operation, attempt, e.getMessage());
				if (attempt > maxRetries) {
					throw new WooCommerceException(operation + " failed: store unreachable", 0, e);
				}
			} catch (RestClientException e) {
				// 2xx with an unreadable body (HTML maintenance page, malformed JSON, wrong
				// content type)
				log.warn("WooCommerce {} returned an unexpected response: {}", operation, e.getMessage());
				throw new WooCommerceException(operation + " failed: unexpected response from store", 0, e);
			}
			sleepBackoff(attempt);
		}
	}

	private static void sleepBackoff(int attempt) {
		try {
			Thread.sleep(200L * (1L << (attempt - 1)));
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new WooCommerceException("Interrupted while waiting to retry", 0, e);
		}
	}
}