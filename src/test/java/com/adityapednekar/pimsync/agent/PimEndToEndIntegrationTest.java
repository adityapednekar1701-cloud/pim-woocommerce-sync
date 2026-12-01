package com.adityapednekar.pimsync.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.exactly;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end through the real controllers, services, enrichment agent (mock
 * LLM), JPA/H2 and the REAL HttpWooCommerceClient (app.wc.mode=http), with
 * WireMock standing in for the WooCommerce store.
 *
 * <p>
 * Uses its own in-memory database name so it cannot collide with other Spring
 * test contexts, and a unique SKU per test because the context is shared
 * between the tests in this class.
 */
@SpringBootTest(properties = { "app.seed.enabled=false", "app.wc.mode=http", "app.wc.consumer-key=ck_test",
		"app.wc.consumer-secret=cs_test", "app.wc.max-retries=3",
		"spring.datasource.url=jdbc:h2:mem:pimdb-e2e;DB_CLOSE_DELAY=-1" })
@AutoConfigureMockMvc
class PimEndToEndIntegrationTest {

	private static final String PRODUCTS = "/wp-json/wc/v3/products";
	private static final String KEY = "ck_test";
	private static final String SECRET = "cs_test";

	@RegisterExtension
	static WireMockExtension wireMock = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

	@DynamicPropertySource
	static void pointWooCommerceClientAtWireMock(DynamicPropertyRegistry registry) {
		registry.add("app.wc.base-url", wireMock::baseUrl);
	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Test
	void createsThenUpdatesWithoutDuplicatingInWooCommerce() throws Exception {
		String sku = "E2E-WC-001";
		stubSkuLookup(sku, "[]");
		wireMock.stubFor(WireMock.post(urlPathEqualTo(PRODUCTS)).withBasicAuth(KEY, SECRET)
				.willReturn(json(201, wcProduct(501, sku))));
		wireMock.stubFor(WireMock.put(urlPathEqualTo(PRODUCTS + "/501")).withBasicAuth(KEY, SECRET)
				.willReturn(json(200, wcProduct(501, sku))));

		long id = createProduct(sku, "cotton t-shirt BLUE", "soft tee");
		enrich(id);

		JsonNode first = sync(id);
		assertThat(first.get("action").asText()).isEqualTo("CREATED");
		assertThat(first.get("status").asText()).isEqualTo("SYNCED");
		assertThat(first.get("wcId").asLong()).isEqualTo(501L);
		// the payload sent to WooCommerce matches the v3 product schema
		wireMock.verify(exactly(1),
				postRequestedFor(urlPathEqualTo(PRODUCTS)).withRequestBody(matchingJsonPath("$.sku", equalTo(sku)))
						.withRequestBody(matchingJsonPath("$.name", equalTo("Cotton T-shirt Blue")))
						.withRequestBody(matchingJsonPath("$.type", equalTo("simple")))
						.withRequestBody(matchingJsonPath("$.regular_price", equalTo("19.99")))
						.withRequestBody(matchingJsonPath("$.attributes[0].name", equalTo("colour"))));

		// edit the product, re-enrich, sync again: must be an UPDATE of the same
		// WooCommerce id
		mockMvc.perform(put("/api/products/{id}", id).contentType(MediaType.APPLICATION_JSON)
				.content(body(sku, "cotton t-shirt BLUE", "soft tee, organic cotton"))).andExpect(status().isOk());
		enrich(id);

		JsonNode second = sync(id);
		assertThat(second.get("action").asText()).isEqualTo("UPDATED");
		assertThat(second.get("wcId").asLong()).isEqualTo(501L);
		wireMock.verify(exactly(1), postRequestedFor(urlPathEqualTo(PRODUCTS))); // still only one create
		wireMock.verify(exactly(1), putRequestedFor(urlPathEqualTo(PRODUCTS + "/501"))
				.withRequestBody(matchingJsonPath("$.description", WireMock.containing("organic cotton"))));
	}

	@Test
	void a503IsRetriedWithBackoffAndThenSucceeds() throws Exception {
		String sku = "E2E-WC-503";
		stubSkuLookup(sku, "[]");
		wireMock.stubFor(
				WireMock.post(urlPathEqualTo(PRODUCTS)).inScenario("flaky store").whenScenarioStateIs(Scenario.STARTED)
						.willReturn(aResponse().withStatus(503)).willSetStateTo("recovered"));
		wireMock.stubFor(WireMock.post(urlPathEqualTo(PRODUCTS)).inScenario("flaky store")
				.whenScenarioStateIs("recovered").willReturn(json(201, wcProduct(502, sku))));

		long id = createProduct(sku, "ceramic COFFEE mug", "holds 350ml");
		enrich(id);

		JsonNode result = sync(id);

		assertThat(result.get("action").asText()).isEqualTo("CREATED");
		assertThat(result.get("status").asText()).isEqualTo("SYNCED");
		assertThat(result.get("wcId").asLong()).isEqualTo(502L);
		wireMock.verify(exactly(2), postRequestedFor(urlPathEqualTo(PRODUCTS))); // 503, then success
	}

	@Test
	void aStorePermanentlyDownEndsInFailedAndRecoversOnResync() throws Exception {
		String sku = "E2E-WC-DOWN";
		stubSkuLookup(sku, "[]");
		wireMock.stubFor(WireMock.post(urlPathEqualTo(PRODUCTS)).willReturn(aResponse().withStatus(503)));

		long id = createProduct(sku, "canvas tote bag", "");
		enrich(id);

		JsonNode failed = sync(id);

		assertThat(failed.get("status").asText()).isEqualTo("FAILED");
		assertThat(failed.get("action").asText()).isEqualTo("FAILED");
		assertThat(failed.get("error").asText()).contains("HTTP 503");
		wireMock.verify(exactly(4), postRequestedFor(urlPathEqualTo(PRODUCTS))); // 1 try + 3 retries

		// the store comes back: a newer stub takes priority, and the same product syncs
		// fine
		wireMock.stubFor(WireMock.post(urlPathEqualTo(PRODUCTS)).willReturn(json(201, wcProduct(503, sku))));

		JsonNode recovered = sync(id);

		assertThat(recovered.get("status").asText()).isEqualTo("SYNCED");
		assertThat(recovered.get("wcId").asLong()).isEqualTo(503L);
		assertThat(recovered.get("error").isNull()).isTrue();
	}

	@Test
	void anUnreadableSuccessResponseEndsInFailedNeverPending() throws Exception {
		String sku = "E2E-WC-HTML";
		stubSkuLookup(sku, "[]");
		wireMock.stubFor(WireMock.post(urlPathEqualTo(PRODUCTS)).willReturn(aResponse().withStatus(200)
				.withHeader("Content-Type", "text/html").withBody("<html>Down for maintenance</html>")));

		long id = createProduct(sku, "wireless mouse", "cheap mouse");
		enrich(id);

		JsonNode result = sync(id);

		assertThat(result.get("status").asText()).isEqualTo("FAILED");
		mockMvc.perform(get("/api/products/{id}", id)).andExpect(status().isOk())
				.andExpect(jsonPath("$.syncStatus").value("FAILED"))
				.andExpect(jsonPath("$.lastError").value("create product failed: unexpected response from store"));
	}

	@Test
	void adoptsAnExistingStoreProductFoundBySkuInsteadOfCreatingADuplicate() throws Exception {
		String sku = "E2E-WC-EXISTING";
		stubSkuLookup(sku, "[" + wcProduct(777, sku) + "]");
		wireMock.stubFor(WireMock.put(urlPathEqualTo(PRODUCTS + "/777")).willReturn(json(200, wcProduct(777, sku))));

		long id = createProduct(sku, "cotton t-shirt BLUE", "soft tee");
		enrich(id);

		JsonNode result = sync(id);

		assertThat(result.get("action").asText()).isEqualTo("UPDATED");
		assertThat(result.get("wcId").asLong()).isEqualTo(777L);
		wireMock.verify(exactly(0), postRequestedFor(urlPathEqualTo(PRODUCTS)));
		wireMock.verify(exactly(1), putRequestedFor(urlPathEqualTo(PRODUCTS + "/777")));
	}

	// ---- helpers ----

	private void stubSkuLookup(String sku, String jsonArray) {
		wireMock.stubFor(WireMock.get(urlPathEqualTo(PRODUCTS)).withQueryParam("sku", equalTo(sku))
				.willReturn(json(200, jsonArray)));
	}

	private static ResponseDefinitionBuilder json(int status, String body) {
		return aResponse().withStatus(status).withHeader("Content-Type", "application/json").withBody(body);
	}

	private static String wcProduct(long id, String sku) {
		return "{\"id\":" + id + ",\"sku\":\"" + sku + "\"}";
	}

	private long createProduct(String sku, String name, String description) throws Exception {
		MvcResult created = mockMvc.perform(
				post("/api/products").contentType(MediaType.APPLICATION_JSON).content(body(sku, name, description)))
				.andExpect(status().isCreated()).andReturn();
		return objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();
	}

	private void enrich(long id) throws Exception {
		mockMvc.perform(post("/api/products/{id}/enrich", id)).andExpect(status().isOk())
				.andExpect(jsonPath("$.syncStatus").value("ENRICHED"));
	}

	private JsonNode sync(long id) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/products/{id}/sync", id)).andExpect(status().isOk()).andReturn();
		return objectMapper.readTree(result.getResponse().getContentAsString());
	}

	private static String body(String sku, String name, String description) {
		return "{\"sku\":\"" + sku + "\",\"name\":\"" + name + "\",\"description\":\"" + description
				+ "\",\"price\":19.99,\"attributes\":{\"Colour\":\"blue\"}}";
	}
}