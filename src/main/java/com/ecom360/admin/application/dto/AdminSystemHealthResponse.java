package com.ecom360.admin.application.dto;

import java.time.Instant;
import java.util.List;

public record AdminSystemHealthResponse(
    Instant generatedAt, String overall, List<ServiceHealth> services) {
  public record ServiceHealth(String key, String label, String status, String detail) {}
}
