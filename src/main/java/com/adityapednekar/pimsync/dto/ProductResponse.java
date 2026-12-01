package com.adityapednekar.pimsync.dto;

import com.adityapednekar.pimsync.model.Product;
import com.adityapednekar.pimsync.model.SyncStatus;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record ProductResponse(Long id, String sku, String name, String description, BigDecimal price, List<String> tags,
		Map<String, String> attributes, SyncStatus syncStatus, Long wcId, String lastError) {

	public static ProductResponse from(Product p) {
		return new ProductResponse(p.getId(), p.getSku(), p.effectiveName(), p.effectiveDescription(), p.getPrice(),
				new ArrayList<>(p.getTags()), new LinkedHashMap<>(p.getAttributes()), p.getSyncStatus(), p.getWcId(),
				p.getLastError());
	}
}
