package com.adityapednekar.pimsync.dto;

import com.adityapednekar.pimsync.model.SyncStatus;

public record SyncResult(Long productId, String sku, SyncStatus status, Long wcId, String action, String error) {
}
