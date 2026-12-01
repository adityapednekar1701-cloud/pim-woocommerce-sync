package com.adityapednekar.pimsync.service;

import com.adityapednekar.pimsync.model.Product;

import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.TreeMap;

/**
 * SHA-256 over the fields that get sent to WooCommerce, used to skip unchanged
 * products.
 */
public final class ContentHasher {

	private ContentHasher() {
	}

	public static String hash(Product p) {
		String price = p.getPrice() == null ? "" : p.getPrice().setScale(2, RoundingMode.HALF_UP).toPlainString();
		String content = String.join("\u001f", nullToEmpty(p.getSku()), nullToEmpty(p.effectiveName()),
				nullToEmpty(p.effectiveDescription()), price, String.join(",", p.getTags()),
				new TreeMap<>(p.getAttributes()).toString());
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 is not available", e);
		}
	}

	private static String nullToEmpty(String s) {
		return s == null ? "" : s;
	}
}
