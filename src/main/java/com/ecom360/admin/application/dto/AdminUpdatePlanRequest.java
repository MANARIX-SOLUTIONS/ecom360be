package com.ecom360.admin.application.dto;

import jakarta.validation.constraints.Min;
import java.util.Map;

/** Partial update of a commercial plan. Omitted fields stay unchanged. */
public record AdminUpdatePlanRequest(
    @Min(0) Integer priceMonthly,
    @Min(0) Integer priceYearly,
    @Min(0) Integer maxUsers,
    @Min(0) Integer maxStores,
    @Min(0) Integer maxProducts,
    @Min(0) Integer maxSalesPerMonth,
    @Min(0) Integer maxClients,
    @Min(0) Integer maxSuppliers,
    @Min(0) Integer dataRetentionMonths,
    Boolean active,
    Map<String, Boolean> features) {}
