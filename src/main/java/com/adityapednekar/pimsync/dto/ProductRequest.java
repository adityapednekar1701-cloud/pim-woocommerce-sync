package com.adityapednekar.pimsync.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Raw product data as received. Limits match the database columns, and the SKU
 * pattern keeps whitespace, control characters and log-forging input out. Price
 * allows at most 10 integer digits and 2 decimals (this also rejects absurd
 * exponents such as 1E+999999999 before anything calls setScale on them).
 */
public record ProductRequest(
		@NotBlank @Size(max = 100) @Pattern(regexp = "^[A-Za-z0-9._-]+$", message = "must contain only letters, digits, '.', '_' and '-'") String sku,
		@NotBlank @Size(max = 255) String name, @Size(max = 4000) String description,
		@NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal price,
		@Size(max = 50) Map<@NotBlank @Size(max = 100) String, @NotBlank @Size(max = 255) String> attributes) {
}