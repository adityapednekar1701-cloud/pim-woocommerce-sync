package com.adityapednekar.pimsync.integration.woocommerce;

import com.adityapednekar.pimsync.dto.WooCommerceProductPayload;
import com.adityapednekar.pimsync.model.Product;
import org.springframework.stereotype.Component;

import java.math.RoundingMode;
import java.util.List;

/** Translates the internal Product into the WooCommerce v3 payload. */
@Component
public class WooCommerceMapper {

	public WooCommerceProductPayload toPayload(Product product) {
		List<WooCommerceProductPayload.Attribute> attributes = product.getAttributes().entrySet().stream()
				.map(e -> new WooCommerceProductPayload.Attribute(e.getKey(), true, List.of(e.getValue()))).toList();

		String price = product.getPrice() == null ? null
				: product.getPrice().setScale(2, RoundingMode.HALF_UP).toPlainString();

		return new WooCommerceProductPayload(product.effectiveName(), "simple", product.getSku(), price,
				product.effectiveDescription(), null, attributes.isEmpty() ? null : attributes);
	}
}
