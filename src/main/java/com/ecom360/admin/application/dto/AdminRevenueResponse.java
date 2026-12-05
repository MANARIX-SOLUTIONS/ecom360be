package com.ecom360.admin.application.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record AdminRevenueResponse(
    String currency, Instant periodFrom, Instant periodTo, List<Point> points) {
  public record Point(LocalDate date, long collected, long outstanding, long failed) {}
}
