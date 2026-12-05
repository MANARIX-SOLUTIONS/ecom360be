package com.ecom360.admin.application.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AdminStatsResponse(
    long businessesCount,
    long usersCount,
    long storesCount,
    /** Merchant POS GMV for the selected period (not SaaS subscription revenue). */
    long monthlyRevenue,
    List<PlanCount> planDistribution,
    List<TopBusiness> topBusinesses,
    long activeBusinessesCount,
    long pendingDemoRequestsCount,
    long activeSubscriptionsCount,
    /** Normalized monthly recurring subscription revenue (active paid plans only). */
    long mrr,
    /** Confirmed subscription collections in the selected period. */
    long saasCollected,
    /** Pending subscription payment intents in the selected period. */
    long saasOutstanding,
    long failedPaymentsCount,
    long failedPaymentsAmount,
    long successfulPaymentsCount,
    long paymentAttemptsCount,
    long previousPeriodCollected,
    long previousPeriodMerchantRevenue,
    String currency,
    Instant periodFrom,
    Instant periodTo,
    Instant generatedAt) {
  public record PlanCount(String plan, int count, int pct) {}

  public record TopBusiness(
      String name,
      String owner,
      long revenue,
      int storesCount,
      String plan,
      UUID id,
      long subscriptionAmount,
      String subscriptionStatus) {}
}
