package com.adityapednekar.pimsync.config;

import com.adityapednekar.pimsync.dto.ProductRequest;
import com.adityapednekar.pimsync.repository.ProductRepository;
import com.adityapednekar.pimsync.service.ProductService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Map;

/** Loads a few messy sample products so the demo has data on startup. */
@Component
@ConditionalOnProperty(name = "app.seed.enabled", havingValue = "true")
public class DataSeeder implements CommandLineRunner {

    private final ProductService productService;
    private final ProductRepository repository;

    public DataSeeder(ProductService productService, ProductRepository repository) {
        this.productService = productService;
        this.repository = repository;
    }

    @Override
    public void run(String... args) {
        if (repository.count() > 0) {
            return;
        }
        productService.create(new ProductRequest("TSHIRT-001", "cotton t-shirt BLUE", "soft tee",
                new BigDecimal("19.99"), Map.of("Colour", "blue", "SIZE", "M")));
        productService.create(new ProductRequest("MUG-002", "ceramic COFFEE mug", "holds 350ml",
                new BigDecimal("8.50"), Map.of("Capacity", "350ml")));
        productService.create(new ProductRequest("BAG-003", "canvas tote bag", "",
                new BigDecimal("14.00"), Map.of()));
        // DEMO- SKUs make the mock LLM fail once so the self-correction loop is visible in the logs
        productService.create(new ProductRequest("DEMO-RETRY-001", "wireless mouse", "cheap mouse",
                new BigDecimal("24.90"), Map.of("Color", "black")));
    }
}
