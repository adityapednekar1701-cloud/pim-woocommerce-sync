package com.adityapednekar.pimsync.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Entity
@Table(name = "products", uniqueConstraints = @UniqueConstraint(columnNames = "sku"))
public class Product {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/**
	 * Optimistic locking: a stale save fails instead of silently overwriting newer
	 * data.
	 */
	@Version
	private Long version;

	@Column(nullable = false)
	private String sku;

	// original data as received
	@Column(nullable = false)
	private String rawName;

	@Column(length = 4000)
	private String rawDescription;

	@Column(precision = 12, scale = 2)
	private BigDecimal price;

	// enriched data (null until enrichment succeeds)
	private String name;

	@Column(length = 4000)
	private String enrichedDescription;

	@ElementCollection(fetch = FetchType.EAGER)
	@CollectionTable(name = "product_tags", joinColumns = @JoinColumn(name = "product_id"))
	@Column(name = "tag")
	private List<String> tags = new ArrayList<>();

	@ElementCollection(fetch = FetchType.EAGER)
	@CollectionTable(name = "product_attributes", joinColumns = @JoinColumn(name = "product_id"))
	@MapKeyColumn(name = "attr_key")
	@Column(name = "attr_value")
	private Map<String, String> attributes = new LinkedHashMap<>();

	// sync state
	private Long wcId;

	private String lastSyncedHash;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private SyncStatus syncStatus = SyncStatus.DRAFT;

	@Column(length = 1000)
	private String lastError;

	private Instant updatedAt = Instant.now();

	@PrePersist
	@PreUpdate
	void touch() {
		this.updatedAt = Instant.now();
	}

	/** Enriched name if available, otherwise the raw one. */
	public String effectiveName() {
		return name != null && !name.isBlank() ? name : rawName;
	}

	/** Enriched description if available, otherwise the raw one. */
	public String effectiveDescription() {
		return enrichedDescription != null && !enrichedDescription.isBlank() ? enrichedDescription : rawDescription;
	}

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public Long getVersion() {
		return version;
	}

	public String getSku() {
		return sku;
	}

	public void setSku(String sku) {
		this.sku = sku;
	}

	public String getRawName() {
		return rawName;
	}

	public void setRawName(String rawName) {
		this.rawName = rawName;
	}

	public String getRawDescription() {
		return rawDescription;
	}

	public void setRawDescription(String rawDescription) {
		this.rawDescription = rawDescription;
	}

	public BigDecimal getPrice() {
		return price;
	}

	public void setPrice(BigDecimal price) {
		this.price = price;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getEnrichedDescription() {
		return enrichedDescription;
	}

	public void setEnrichedDescription(String enrichedDescription) {
		this.enrichedDescription = enrichedDescription;
	}

	public List<String> getTags() {
		return tags;
	}

	public void setTags(List<String> newTags) {
		List<String> copy = newTags == null ? List.of() : new ArrayList<>(newTags);
		this.tags.clear();
		this.tags.addAll(copy);
	}

	public Map<String, String> getAttributes() {
		return attributes;
	}

	public void setAttributes(Map<String, String> newAttributes) {
		Map<String, String> copy = newAttributes == null ? Map.of() : new LinkedHashMap<>(newAttributes);
		this.attributes.clear();
		this.attributes.putAll(copy);
	}

	public Long getWcId() {
		return wcId;
	}

	public void setWcId(Long wcId) {
		this.wcId = wcId;
	}

	public String getLastSyncedHash() {
		return lastSyncedHash;
	}

	public void setLastSyncedHash(String lastSyncedHash) {
		this.lastSyncedHash = lastSyncedHash;
	}

	public SyncStatus getSyncStatus() {
		return syncStatus;
	}

	public void setSyncStatus(SyncStatus syncStatus) {
		this.syncStatus = syncStatus;
	}

	public String getLastError() {
		return lastError;
	}

	public void setLastError(String lastError) {
		this.lastError = lastError;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}
}