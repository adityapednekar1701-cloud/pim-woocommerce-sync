package com.adityapednekar.pimsync.integration.woocommerce;

import com.adityapednekar.pimsync.dto.WooCommerceProductPayload;
import com.adityapednekar.pimsync.dto.WooCommerceProductResponse;
import com.adityapednekar.pimsync.exception.WooCommerceException;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * In-memory store standing in for WooCommerce (the default). Needs no network.
 * Mimics the real behaviour that matters: unique SKUs, ids assigned on create.
 */
@Component
@ConditionalOnProperty(name = "app.wc.mode", havingValue = "mock", matchIfMissing = true)
public class MockWooCommerceClient implements WooCommerceClient {

	private static final Logger log = LoggerFactory.getLogger(MockWooCommerceClient.class);

	private final Map<Long, WooCommerceProductPayload> productsById = new ConcurrentHashMap<>();
	private final Map<String, Long> idsBySku = new ConcurrentHashMap<>();
	private final AtomicLong nextId = new AtomicLong(1000);

	@PostConstruct
	void warnAboutMockMode() {
		log.warn("WooCommerce client is in MOCK mode (app.wc.mode=mock): products are marked SYNCED "
				+ "but nothing is sent to a real store. Set app.wc.mode=http for a real sync.");
	}

	@Override
	public Optional<WooCommerceProductResponse> findBySku(String sku) {
		return Optional.ofNullable(idsBySku.get(sku)).map(id -> new WooCommerceProductResponse(id, sku));
	}

	@Override
	public synchronized WooCommerceProductResponse createProduct(WooCommerceProductPayload payload) {
		if (idsBySku.containsKey(payload.sku())) {
			throw new WooCommerceException("Invalid or duplicate SKU: " + payload.sku(), 400);
		}
		long id = nextId.incrementAndGet();
		productsById.put(id, payload);
		idsBySku.put(payload.sku(), id);
		return new WooCommerceProductResponse(id, payload.sku());
	}

	@Override
	public synchronized WooCommerceProductResponse updateProduct(long wcId, WooCommerceProductPayload payload) {
		if (!productsById.containsKey(wcId)) {
			throw new WooCommerceException("No product with id " + wcId, 404);
		}
		productsById.put(wcId, payload);
		return new WooCommerceProductResponse(wcId, payload.sku());
	}

	/** Number of products held in the fake store (handy for idempotency tests). */
	public int storedCount() {
		return productsById.size();
	}
}