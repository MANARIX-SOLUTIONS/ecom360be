package com.ecom360.admin.application.dto;

import jakarta.validation.constraints.NotNull;

public record AdminFeatureFlagUpdateRequest(@NotNull Boolean enabled) {}
