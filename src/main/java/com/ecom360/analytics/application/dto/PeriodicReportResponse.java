package com.ecom360.analytics.application.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Rapport d'activité trimestriel, annuel, ou d'un mois de l'année. Les montants
 * sont des entiers
 * FCFA (ou la devise du commerce). Le résultat est le CA des ventes terminées
 * moins les dépenses,
 * pas un solde bancaire.
 */
public record PeriodicReportResponse(
        String granularity,
        String label,
        String currency,
        LocalDate periodStart,
        LocalDate periodEnd,
        boolean inProgress,
        String comparisonMode,
        LocalDate comparisonStart,
        LocalDate comparisonEnd,
        boolean retentionClamped,
        UUID storeId,
        String storeName,
        List<StoreRef> storeScope,
        Instant generatedAt,
        Kpis kpis,
        Comparison comparison,
        List<MonthPoint> months,
        List<DayPoint> days,
        List<QuarterPoint> quarters,
        List<PaymentShare> payments,
        List<CategoryShare> expensesByCategory,
        List<TopProduct> topProducts,
        List<TopMarginProduct> topMarginProducts,
        List<StoreStats> stores,
        String revenueBasis,
        String profitBasis,
        String marginBasis) {

    public record StoreRef(UUID storeId, String storeName) {
    }

    public record Kpis(
            long revenue,
            long expenses,
            long profit,
            long salesCount,
            double averageBasket,
            Long grossMargin) {
    }

    public record MoneyDelta(long absolute, Double percent) {
    }

    public record BasketDelta(double absolute, Double percent) {
    }

    public record Comparison(
            Kpis kpis,
            MoneyDelta revenue,
            MoneyDelta expenses,
            MoneyDelta profit,
            MoneyDelta salesCount,
            BasketDelta averageBasket,
            MoneyDelta grossMargin) {
    }

    public record MonthPoint(
            String month, long revenue, long expenses, long profit, long salesCount) {
    }

    /**
     * Jour civil du mois détaillé. Absent (liste vide) sur le rapport trimestriel
     * ou annuel.
     */
    public record DayPoint(String date, long revenue, long expenses, long profit, long salesCount) {
    }

    public record QuarterPoint(
            int quarter, String label, long revenue, long expenses, long profit, long salesCount) {
    }

    public record PaymentShare(String method, long amount, double sharePercent) {
    }

    public record CategoryShare(UUID categoryId, String name, long amount, double sharePercent) {
    }

    public record TopProduct(
            UUID productId, String productName, long totalQuantity, long totalRevenue) {
    }

    public record TopMarginProduct(UUID productId, String productName, long marginAmount) {
    }

    public record StoreStats(
            UUID storeId,
            String storeName,
            long revenue,
            long salesCount,
            double sharePercent,
            long expenses,
            long profit,
            double expenseSharePercent) {
    }
}
