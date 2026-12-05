package com.ecom360.tenant.application.dto;

import java.util.List;
import java.util.UUID;

public record BusinessUserResponse(
    UUID id,
    UUID userId,
    String fullName,
    String email,
    String role,
    String roleName,
    Boolean isActive,
    List<UUID> storeIds,
    List<String> storeNames) {}
