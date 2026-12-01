package com.adityapednekar.pimsync.controller;

import com.adityapednekar.pimsync.dto.ProductRequest;
import com.adityapednekar.pimsync.dto.ProductResponse;
import com.adityapednekar.pimsync.dto.SyncResult;
import com.adityapednekar.pimsync.service.ProductService;
import com.adityapednekar.pimsync.service.SyncService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/products")
@Tag(name = "Products")
public class ProductController {

    private final ProductService productService;
    private final SyncService syncService;

    public ProductController(ProductService productService, SyncService syncService) {
        this.productService = productService;
        this.syncService = syncService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a product from raw data")
    public ProductResponse create(@Valid @RequestBody ProductRequest request) {
        return productService.create(request);
    }

    @GetMapping
    @Operation(summary = "List all products")
    public List<ProductResponse> list() {
        return productService.list();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one product")
    public ProductResponse get(@PathVariable Long id) {
        return productService.get(id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update raw data (resets enrichment)")
    public ProductResponse update(@PathVariable Long id, @Valid @RequestBody ProductRequest request) {
        return productService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a product")
    public void delete(@PathVariable Long id) {
        productService.delete(id);
    }

    @PostMapping("/{id}/enrich")
    @Operation(summary = "Run the AI enrichment agent")
    public ProductResponse enrich(@PathVariable Long id) {
        return productService.enrich(id);
    }

    @PostMapping("/{id}/sync")
    @Operation(summary = "Sync one product to WooCommerce (create or update)")
    public SyncResult sync(@PathVariable Long id) {
        return syncService.sync(id);
    }

    @PostMapping("/sync/retry-failed")
    @Operation(summary = "Retry every product whose last sync failed")
    public List<SyncResult> retryFailed() {
        return syncService.retryFailed();
    }
}
