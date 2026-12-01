package com.adityapednekar.pimsync.repository;

import com.adityapednekar.pimsync.model.Product;
import com.adityapednekar.pimsync.model.SyncStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {

	Optional<Product> findBySku(String sku);

	boolean existsBySku(String sku);

	List<Product> findBySyncStatus(SyncStatus syncStatus);
}
