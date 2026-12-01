package com.adityapednekar.pimsync.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI pimSyncOpenApi() {
        return new OpenAPI().info(new Info()
                .title("PIM to WooCommerce Sync API")
                .description("Product catalogue with AI enrichment and idempotent sync to WooCommerce")
                .version("0.0.1"));
    }
}
