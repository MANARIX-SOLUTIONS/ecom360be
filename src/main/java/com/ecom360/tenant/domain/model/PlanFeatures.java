package com.ecom360.tenant.domain.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Stable keys for plan entitlements and per-business overrides. */
public final class PlanFeatures {

  public static final String EXPENSES = "expenses";
  public static final String REPORTS = "reports";
  public static final String ADVANCED_REPORTS = "advanced_reports";
  public static final String MULTI_PAYMENT = "multi_payment";
  public static final String EXPORT_PDF = "export_pdf";
  public static final String EXPORT_EXCEL = "export_excel";
  public static final String CLIENT_CREDITS = "client_credits";
  public static final String SUPPLIER_TRACKING = "supplier_tracking";
  public static final String ROLE_MANAGEMENT = "role_management";
  public static final String API = "api";
  public static final String CUSTOM_BRANDING = "custom_branding";
  public static final String PRIORITY_SUPPORT = "priority_support";
  public static final String ACCOUNT_MANAGER = "account_manager";
  public static final String STOCK_ALERTS = "stock_alerts";
  public static final String DELIVERY_COURIERS = "delivery_couriers";
  public static final String GLOBAL_VIEW = "global_view";
  public static final String POS_ONLINE_PAYMENT = "pos_online_payment";

  public record Definition(String key, String label) {}

  public static final List<Definition> ALL =
      List.of(
          new Definition(EXPENSES, "Dépenses"),
          new Definition(REPORTS, "Rapports"),
          new Definition(ADVANCED_REPORTS, "Rapports avancés"),
          new Definition(MULTI_PAYMENT, "Paiements multiples"),
          new Definition(EXPORT_PDF, "Export PDF"),
          new Definition(EXPORT_EXCEL, "Export Excel"),
          new Definition(CLIENT_CREDITS, "Crédits clients"),
          new Definition(SUPPLIER_TRACKING, "Fournisseurs"),
          new Definition(ROLE_MANAGEMENT, "Rôles"),
          new Definition(API, "API"),
          new Definition(CUSTOM_BRANDING, "Marque"),
          new Definition(PRIORITY_SUPPORT, "Support prioritaire"),
          new Definition(ACCOUNT_MANAGER, "Account manager"),
          new Definition(STOCK_ALERTS, "Alertes stock"),
          new Definition(DELIVERY_COURIERS, "Livreurs"),
          new Definition(GLOBAL_VIEW, "Vue globale"),
          new Definition(POS_ONLINE_PAYMENT, "Paiement mobile au POS"));

  private PlanFeatures() {}

  public static boolean known(String key) {
    return ALL.stream().anyMatch(item -> item.key().equals(key));
  }

  public static boolean onPlan(Plan plan, String key) {
    if (plan == null) return false;
    return switch (key) {
      case EXPENSES -> Boolean.TRUE.equals(plan.getFeatureExpenses());
      case REPORTS -> Boolean.TRUE.equals(plan.getFeatureReports());
      case ADVANCED_REPORTS -> Boolean.TRUE.equals(plan.getFeatureAdvancedReports());
      case MULTI_PAYMENT -> Boolean.TRUE.equals(plan.getFeatureMultiPayment());
      case EXPORT_PDF -> Boolean.TRUE.equals(plan.getFeatureExportPdf());
      case EXPORT_EXCEL -> Boolean.TRUE.equals(plan.getFeatureExportExcel());
      case CLIENT_CREDITS -> Boolean.TRUE.equals(plan.getFeatureClientCredits());
      case SUPPLIER_TRACKING -> Boolean.TRUE.equals(plan.getFeatureSupplierTracking());
      case ROLE_MANAGEMENT -> Boolean.TRUE.equals(plan.getFeatureRoleManagement());
      case API -> Boolean.TRUE.equals(plan.getFeatureApi());
      case CUSTOM_BRANDING -> Boolean.TRUE.equals(plan.getFeatureCustomBranding());
      case PRIORITY_SUPPORT -> Boolean.TRUE.equals(plan.getFeaturePrioritySupport());
      case ACCOUNT_MANAGER -> Boolean.TRUE.equals(plan.getFeatureAccountManager());
      case STOCK_ALERTS -> Boolean.TRUE.equals(plan.getFeatureStockAlerts());
      case DELIVERY_COURIERS -> Boolean.TRUE.equals(plan.getFeatureDeliveryCouriers());
      case GLOBAL_VIEW -> Boolean.TRUE.equals(plan.getFeatureGlobalView());
      case POS_ONLINE_PAYMENT -> Boolean.TRUE.equals(plan.getFeaturePosOnlinePayment());
      default -> false;
    };
  }

  public static void apply(Plan plan, String key, boolean enabled) {
    switch (key) {
      case EXPENSES -> plan.setFeatureExpenses(enabled);
      case REPORTS -> plan.setFeatureReports(enabled);
      case ADVANCED_REPORTS -> plan.setFeatureAdvancedReports(enabled);
      case MULTI_PAYMENT -> plan.setFeatureMultiPayment(enabled);
      case EXPORT_PDF -> plan.setFeatureExportPdf(enabled);
      case EXPORT_EXCEL -> plan.setFeatureExportExcel(enabled);
      case CLIENT_CREDITS -> plan.setFeatureClientCredits(enabled);
      case SUPPLIER_TRACKING -> plan.setFeatureSupplierTracking(enabled);
      case ROLE_MANAGEMENT -> plan.setFeatureRoleManagement(enabled);
      case API -> plan.setFeatureApi(enabled);
      case CUSTOM_BRANDING -> plan.setFeatureCustomBranding(enabled);
      case PRIORITY_SUPPORT -> plan.setFeaturePrioritySupport(enabled);
      case ACCOUNT_MANAGER -> plan.setFeatureAccountManager(enabled);
      case STOCK_ALERTS -> plan.setFeatureStockAlerts(enabled);
      case DELIVERY_COURIERS -> plan.setFeatureDeliveryCouriers(enabled);
      case GLOBAL_VIEW -> plan.setFeatureGlobalView(enabled);
      case POS_ONLINE_PAYMENT -> plan.setFeaturePosOnlinePayment(enabled);
      default -> throw new IllegalArgumentException("Fonctionnalité inconnue : " + key);
    }
  }

  public static Map<String, Boolean> snapshot(Plan plan) {
    Map<String, Boolean> values = new LinkedHashMap<>();
    for (Definition definition : ALL) {
      values.put(definition.key(), onPlan(plan, definition.key()));
    }
    return values;
  }

  public static List<String> enabledLabels(Plan plan) {
    return ALL.stream().filter(item -> onPlan(plan, item.key())).map(Definition::label).toList();
  }

  /** Override wins when present. A missing plan and a missing override is off. */
  public static boolean effective(Plan plan, Boolean override, String key) {
    if (override != null) return override;
    return onPlan(plan, key);
  }
}
