package com.adityapednekar.pimsync.service;

import com.adityapednekar.pimsync.dto.SyncResult;
import com.adityapednekar.pimsync.dto.WooCommerceProductPayload;
import com.adityapednekar.pimsync.dto.WooCommerceProductResponse;
import com.adityapednekar.pimsync.exception.ProductNotFoundException;
import com.adityapednekar.pimsync.exception.WooCommerceException;
import com.adityapednekar.pimsync.integration.woocommerce.WooCommerceClient;
import com.adityapednekar.pimsync.integration.woocommerce.WooCommerceMapper;
import com.adityapednekar.pimsync.model.Product;
import com.adityapednekar.pimsync.model.SyncStatus;
import com.adityapednekar.pimsync.repository.ProductRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * Pushes products to WooCommerce without ever creating duplicates: known
 * WooCommerce id -> update; unknown id -> look up by SKU first, then create or
 * update. Failures are recorded on the product (FAILED) instead of being
 * thrown, so a product is never left in PENDING.
 */
@Service
public class SyncService {

	private static final Logger log = LoggerFactory.getLogger(SyncService.class);

	private final ProductRepository repository;
	private final WooCommerceClient client;
	private final WooCommerceMapper mapper;

	public SyncService(ProductRepository repository, WooCommerceClient client, WooCommerceMapper mapper) {
		this.repository = repository;
		this.client = client;
		this.mapper = mapper;
	}

	public SyncResult sync(Long id) {
		Product product = repository.findById(id).orElseThrow(() -> new ProductNotFoundException(id));
		return syncProduct(product);
	}

	public List<SyncResult> retryFailed() {
		return repository.findBySyncStatus(SyncStatus.FAILED).stream().map(p -> {
			try {
				return syncProduct(p);
			} catch (ObjectOptimisticLockingFailureException e) {
				log.warn("Skipping product id={}: modified concurrently", p.getId());
				return new SyncResult(p.getId(), p.getSku(), SyncStatus.FAILED, p.getWcId(), "SKIPPED_CONFLICT",
						"Modified concurrently, retry later");
			}
		}).toList();
	}

	private SyncResult syncProduct(Product product) {
		String hash = ContentHasher.hash(product);
		if (product.getSyncStatus() == SyncStatus.SYNCED && product.getWcId() != null
				&& hash.equals(product.getLastSyncedHash())) {
			return result(product, "SKIPPED_UNCHANGED");
		}

		product.setSyncStatus(SyncStatus.PENDING);
		product = repository.save(product);

		try {
			WooCommerceProductPayload payload = mapper.toPayload(product);
			Long wcId = product.getWcId();
			String action;

			if (wcId == null) {
				Optional<WooCommerceProductResponse> existing = client.findBySku(product.getSku());
				if (existing.isPresent()) {
					wcId = existing.get().id();
					client.updateProduct(wcId, payload);
					action = "UPDATED";
				} else {
					wcId = client.createProduct(payload).id();
					action = "CREATED";
				}
			} else {
				client.updateProduct(wcId, payload);
				action = "UPDATED";
			}

			product.setWcId(wcId);
			product.setLastSyncedHash(hash);
			product.setSyncStatus(SyncStatus.SYNCED);
			product.setLastError(null);
			product = repository.save(product);
			return result(product, action);
		} catch (ObjectOptimisticLockingFailureException e) {
			// someone else changed the product while we were syncing: surface it as a 409
			throw e;
		} catch (Exception e) {
			log.error("Sync failed for product id={}", product.getId(), e);
			product.setSyncStatus(SyncStatus.FAILED);
			product.setLastError(
					e instanceof WooCommerceException ? truncate(e.getMessage()) : "Unexpected error during sync");
			product = repository.save(product);
			return result(product, "FAILED");
		}
	}

	private static SyncResult result(Product p, String action) {
		return new SyncResult(p.getId(), p.getSku(), p.getSyncStatus(), p.getWcId(), action, p.getLastError());
	}

	private static String truncate(String message) {
		if (message == null) {
			return "Unknown error";
		}
		return message.length() <= 900 ? message : message.substring(0, 900);
	}
}