package com.ecom360.admin.application.dto;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Plan catalog item for admin dropdowns and the plans page. */
public record AdminPlanItem(
    UUID id,
    String slug,
    String name,
    int priceMonthly,
    int priceYearly,
    int maxStores,
    int maxUsers,
    boolean active,
    long subscribedCompanies,
    List<String> entitlements,
    int maxProducts,
    int maxSalesPerMonth,
    int maxClients,
    int maxSuppliers,
    int dataRetentionMonths,
    Map<String, Boolean> features) {}
