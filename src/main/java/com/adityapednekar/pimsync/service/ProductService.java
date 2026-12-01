package com.adityapednekar.pimsync.service;

import com.adityapednekar.pimsync.agent.EnrichmentAgent;
import com.adityapednekar.pimsync.agent.EnrichmentOutcome;
import com.adityapednekar.pimsync.dto.EnrichmentResult;
import com.adityapednekar.pimsync.dto.ProductRequest;
import com.adityapednekar.pimsync.dto.ProductResponse;
import com.adityapednekar.pimsync.exception.DuplicateSkuException;
import com.adityapednekar.pimsync.exception.ProductNotFoundException;
import com.adityapednekar.pimsync.model.Product;
import com.adityapednekar.pimsync.model.SyncStatus;
import com.adityapednekar.pimsync.repository.ProductRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ProductService {

	private static final int MAX_ERROR_LENGTH = 900;

	private final ProductRepository repository;
	private final EnrichmentAgent enrichmentAgent;

	public ProductService(ProductRepository repository, EnrichmentAgent enrichmentAgent) {
		this.repository = repository;
		this.enrichmentAgent = enrichmentAgent;
	}

	@Transactional
	public ProductResponse create(ProductRequest request) {
		String sku = request.sku().trim();
		if (repository.existsBySku(sku)) {
			throw new DuplicateSkuException(sku);
		}
		Product product = new Product();
		product.setSku(sku);
		applyRawData(product, request);
		try {
			return ProductResponse.from(repository.save(product));
		} catch (DataIntegrityViolationException e) {
			// two concurrent requests passed the check above; the unique constraint caught
			// the second one
			throw new DuplicateSkuException(sku);
		}
	}

	@Transactional(readOnly = true)
	public List<ProductResponse> list() {
		return repository.findAll().stream().map(ProductResponse::from).toList();
	}

	@Transactional(readOnly = true)
	public ProductResponse get(Long id) {
		return ProductResponse.from(find(id));
	}

	/**
	 * Editing the raw data discards earlier enrichment, so the product must be
	 * enriched again.
	 */
	@Transactional
	public ProductResponse update(Long id, ProductRequest request) {
		Product product = find(id);
		if (!product.getSku().equals(request.sku().trim())) {
			throw new IllegalArgumentException("SKU cannot be changed");
		}
		applyRawData(product, request);
		product.setName(null);
		product.setEnrichedDescription(null);
		product.setTags(List.of());
		product.setSyncStatus(SyncStatus.DRAFT);
		product.setLastError(null);
		return ProductResponse.from(repository.save(product));
	}

	@Transactional
	public void delete(Long id) {
		repository.delete(find(id));
	}

	/**
	 * Runs the enrichment agent and stores its output.
	 *
	 * <p>
	 * Deliberately NOT @Transactional: the agent can make up to three slow LLM
	 * calls, and a transaction would hold a database connection for all of them.
	 * Each repository call below is its own short transaction, and the @Version
	 * field on Product rejects the save if the product changed in the meantime.
	 */
	public ProductResponse enrich(Long id) {
		Product product = find(id);
		EnrichmentOutcome outcome = enrichmentAgent.enrich(product.getSku(), product.getRawName(),
				product.getRawDescription(), product.getAttributes());

		if (outcome.usedFallback()) {
			product.setLastError(
					truncate("Enrichment fell back to original data: " + String.join(" | ", outcome.lastErrors())));
		} else {
			EnrichmentResult result = outcome.result();
			product.setName(result.title());
			product.setEnrichedDescription(result.description());
			product.setTags(result.tags());
			if (!result.attributes().isEmpty()) {
				product.setAttributes(result.attributes());
			}
			product.setSyncStatus(SyncStatus.ENRICHED);
			product.setLastError(null);
		}
		return ProductResponse.from(repository.save(product));
	}

	private void applyRawData(Product product, ProductRequest request) {
		product.setRawName(request.name().trim());
		product.setRawDescription(request.description());
		product.setPrice(request.price());
		product.setAttributes(request.attributes());
	}

	private Product find(Long id) {
		return repository.findById(id).orElseThrow(() -> new ProductNotFoundException(id));
	}

	private static String truncate(String message) {
		return message.length() <= MAX_ERROR_LENGTH ? message : message.substring(0, MAX_ERROR_LENGTH);
	}
}