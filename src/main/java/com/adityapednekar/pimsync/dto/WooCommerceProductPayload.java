package com.adityapednekar.pimsync.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Body for POST/PUT /wp-json/wc/v3/products (simple products). Tags and
 * categories are left out on purpose: WooCommerce accepts them by id only.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WooCommerceProductPayload(String name, String type, String sku,
		@JsonProperty("regular_price") String regularPrice, String description,
		@JsonProperty("short_description") String shortDescription, List<Attribute> attributes) {

	public record Attribute(String name, boolean visible, List<String> options) {
	}
}
