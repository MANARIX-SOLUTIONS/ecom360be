package com.ecom360.admin.application.dto;

import java.time.Instant;
import java.util.UUID;

public record AdminStoreListItem(
    UUID id,
    UUID businessId,
    String businessName,
    String name,
    String address,
    String phone,
    boolean active,
    Instant createdAt) {}
