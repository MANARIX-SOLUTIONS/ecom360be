package com.ecom360.admin.application.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record AdminInvoiceResponse(
    UUID id,
    String number,
    UUID businessId,
    String businessName,
    UUID subscriptionId,
    int amount,
    String currency,
    String status,
    String paymentMethod,
    String provider,
    String externalRef,
    UUID paymentIntentId,
    LocalDate dueDate,
    LocalDate paidAt,
    Instant createdAt) {}
