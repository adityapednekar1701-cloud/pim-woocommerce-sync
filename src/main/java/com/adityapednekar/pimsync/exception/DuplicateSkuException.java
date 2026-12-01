package com.adityapednekar.pimsync.exception;

public class DuplicateSkuException extends RuntimeException {
	public DuplicateSkuException(String sku) {
		super("A product with SKU '" + sku + "' already exists");
	}
}
