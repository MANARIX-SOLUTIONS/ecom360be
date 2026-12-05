package com.ecom360.admin.application.dto;

import jakarta.validation.constraints.NotNull;
import java.util.Map;

/**
 * Replaces per-business overrides. A key set to {@code null} inherits the plan. Keys omitted are
 * cleared, so the map is the full desired exception set.
 */
public record AdminBusinessFeaturesUpdateRequest(@NotNull Map<String, Boolean> overrides) {}
