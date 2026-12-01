package com.adityapednekar.pimsync.exception;

public class WooCommerceException extends RuntimeException {

	private final int status;

	public WooCommerceException(String message, int status) {
		super(message);
		this.status = status;
	}

	public WooCommerceException(String message, int status, Throwable cause) {
		super(message, cause);
		this.status = status;
	}

	/**
	 * HTTP status from WooCommerce, or 0 when there was no response (network
	 * error).
	 */
	public int getStatus() {
		return status;
	}
}
