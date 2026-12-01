package com.adityapednekar.pimsync.integration.woocommerce;

import com.adityapednekar.pimsync.dto.WooCommerceProductPayload;
import com.adityapednekar.pimsync.dto.WooCommerceProductResponse;

import java.util.Optional;

/**
 * Adapter interface hiding the WooCommerce REST API. The sync service only
 * knows this interface; the implementation is chosen by app.wc.mode.
 */
public interface WooCommerceClient {

	/**
	 * GET /products?sku=... ; empty when the store has no product with that SKU.
	 */
	Optional<WooCommerceProductResponse> findBySku(String sku);

	/** POST /products */
	WooCommerceProductResponse createProduct(WooCommerceProductPayload payload);

	/** PUT /products/{id} */
	WooCommerceProductResponse updateProduct(long wcId, WooCommerceProductPayload payload);
}
