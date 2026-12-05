package com.ecom360.admin.application.dto;

import java.time.Instant;
import java.util.UUID;

public record AdminFeatureFlagResponse(
    UUID id, String key, String label, String description, boolean enabled, Instant updatedAt) {}
