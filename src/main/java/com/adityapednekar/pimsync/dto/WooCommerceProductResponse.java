package com.adityapednekar.pimsync.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** The only parts of the WooCommerce product response this app needs. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record WooCommerceProductResponse(Long id, String sku) {
}
