package com.adityapednekar.pimsync.service;

import com.adityapednekar.pimsync.dto.SyncResult;
import com.adityapednekar.pimsync.exception.WooCommerceException;
import com.adityapednekar.pimsync.integration.woocommerce.MockWooCommerceClient;
import com.adityapednekar.pimsync.integration.woocommerce.WooCommerceClient;
import com.adityapednekar.pimsync.integration.woocommerce.WooCommerceMapper;
import com.adityapednekar.pimsync.model.Product;
import com.adityapednekar.pimsync.model.SyncStatus;
import com.adityapednekar.pimsync.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SyncServiceTest {

	private ProductRepository repository;
	private Product product;

	@BeforeEach
	void setUp() {
		repository = mock(ProductRepository.class);
		when(repository.save(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));

		product = new Product();
		ReflectionTestUtils.setField(product, "id", 1L);
		product.setSku("TSHIRT-001");
		product.setRawName("cotton t-shirt");
		product.setRawDescription("soft tee");
		product.setPrice(new BigDecimal("19.99"));
		when(repository.findById(1L)).thenReturn(Optional.of(product));
	}

	@Test
	void createsOnFirstSyncThenUpdatesWithoutDuplicating() {
		MockWooCommerceClient client = new MockWooCommerceClient();
		SyncService service = new SyncService(repository, client, new WooCommerceMapper());

		SyncResult first = service.sync(1L);
		assertThat(first.action()).isEqualTo("CREATED");
		assertThat(first.status()).isEqualTo(SyncStatus.SYNCED);
		Long wcId = first.wcId();
		assertThat(wcId).isNotNull();

		product.setRawDescription("soft tee, now in organic cotton");
		SyncResult second = service.sync(1L);

		assertThat(second.action()).isEqualTo("UPDATED");
		assertThat(second.wcId()).isEqualTo(wcId);
		assertThat(client.storedCount()).isEqualTo(1);
	}

	@Test
	void skipsWhenNothingChanged() {
		MockWooCommerceClient client = new MockWooCommerceClient();
		SyncService service = new SyncService(repository, client, new WooCommerceMapper());

		service.sync(1L);
		SyncResult again = service.sync(1L);

		assertThat(again.action()).isEqualTo("SKIPPED_UNCHANGED");
		assertThat(client.storedCount()).isEqualTo(1);
	}

	@Test
	void adoptsAnExistingStoreProductFoundBySku() {
		MockWooCommerceClient client = new MockWooCommerceClient();
		SyncService service = new SyncService(repository, client, new WooCommerceMapper());
		service.sync(1L);

		product.setWcId(null);
		product.setSyncStatus(SyncStatus.DRAFT);
		SyncResult result = service.sync(1L);

		assertThat(result.action()).isEqualTo("UPDATED");
		assertThat(client.storedCount()).isEqualTo(1);
	}

	@Test
	void marksTheProductFailedInsteadOfThrowing() {
		WooCommerceClient client = mock(WooCommerceClient.class);
		when(client.findBySku(any())).thenThrow(new WooCommerceException("store unavailable", 503));
		SyncService service = new SyncService(repository, client, new WooCommerceMapper());

		SyncResult result = service.sync(1L);

		assertThat(result.status()).isEqualTo(SyncStatus.FAILED);
		assertThat(result.action()).isEqualTo("FAILED");
		assertThat(result.error()).contains("store unavailable");
	}

	@Test
	void unexpectedErrorsEndInFailedNotPendingAndDoNotLeakDetails() {
		WooCommerceClient client = mock(WooCommerceClient.class);
		when(client.findBySku(any())).thenThrow(new IllegalStateException("boom at http://internal-host:8081"));
		SyncService service = new SyncService(repository, client, new WooCommerceMapper());

		SyncResult result = service.sync(1L);

		assertThat(result.status()).isEqualTo(SyncStatus.FAILED);
		assertThat(product.getSyncStatus()).isEqualTo(SyncStatus.FAILED);
		assertThat(result.error()).isEqualTo("Unexpected error during sync");
	}

	@Test
	void aFailedProductCanBeRetriedSuccessfully() {
		WooCommerceClient flaky = mock(WooCommerceClient.class);
		when(flaky.findBySku(any())).thenThrow(new WooCommerceException("store unavailable", 503));
		SyncService failing = new SyncService(repository, flaky, new WooCommerceMapper());
		assertThat(failing.sync(1L).status()).isEqualTo(SyncStatus.FAILED);

		when(repository.findBySyncStatus(SyncStatus.FAILED)).thenReturn(java.util.List.of(product));
		SyncService working = new SyncService(repository, new MockWooCommerceClient(), new WooCommerceMapper());

		SyncResult retried = working.retryFailed().get(0);

		assertThat(retried.status()).isEqualTo(SyncStatus.SYNCED);
		assertThat(retried.action()).isEqualTo("CREATED");
		assertThat(retried.error()).isNull();
	}
}