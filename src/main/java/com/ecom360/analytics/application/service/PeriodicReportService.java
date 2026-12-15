package com.ecom360.analytics.application.service;

import com.ecom360.analytics.application.MonthlyReportSeries;
import com.ecom360.analytics.application.PeriodicReportWindow;
import com.ecom360.analytics.application.PeriodicReportWindow.Granularity;
import com.ecom360.analytics.application.ReportFigures;
import com.ecom360.analytics.application.dto.PeriodicReportResponse;
import com.ecom360.analytics.application.dto.PeriodicReportResponse.BasketDelta;
import com.ecom360.analytics.application.dto.PeriodicReportResponse.CategoryShare;
import com.ecom360.analytics.application.dto.PeriodicReportResponse.Comparison;
import com.ecom360.analytics.application.dto.PeriodicReportResponse.DayPoint;
import com.ecom360.analytics.application.dto.PeriodicReportResponse.Kpis;
import com.ecom360.analytics.application.dto.PeriodicReportResponse.MoneyDelta;
import com.ecom360.analytics.application.dto.PeriodicReportResponse.MonthPoint;
import com.ecom360.analytics.application.dto.PeriodicReportResponse.PaymentShare;
import com.ecom360.analytics.application.dto.PeriodicReportResponse.QuarterPoint;
import com.ecom360.analytics.application.dto.PeriodicReportResponse.StoreRef;
import com.ecom360.analytics.application.dto.PeriodicReportResponse.StoreStats;
import com.ecom360.analytics.application.dto.PeriodicReportResponse.TopMarginProduct;
import com.ecom360.analytics.application.dto.PeriodicReportResponse.TopProduct;
import com.ecom360.catalog.domain.model.Product;
import com.ecom360.catalog.domain.repository.ProductRepository;
import com.ecom360.expense.domain.model.ExpenseCategory;
import com.ecom360.expense.domain.repository.ExpenseCategoryRepository;
import com.ecom360.expense.domain.repository.ExpenseRepository;
import com.ecom360.identity.application.service.RolePermissionService;
import com.ecom360.identity.domain.model.Permission;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.sales.domain.repository.SaleLineRepository;
import com.ecom360.sales.domain.repository.SaleRepository;
import com.ecom360.shared.domain.exception.AccessDeniedException;
import com.ecom360.store.domain.model.Store;
import com.ecom360.store.domain.repository.StoreRepository;
import com.ecom360.tenant.application.service.SubscriptionService;
import com.ecom360.tenant.domain.model.Business;
import com.ecom360.tenant.domain.model.BusinessUserStore;
import com.ecom360.tenant.domain.repository.BusinessRepository;
import com.ecom360.tenant.domain.repository.BusinessUserRepository;
import com.ecom360.tenant.domain.repository.BusinessUserStoreRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class PeriodicReportService {

  static final String REVENUE_BASIS = "COMPLETED_SALES_TTC";
  static final String PROFIT_BASIS = "REVENUE_MINUS_EXPENSES";
  static final String MARGIN_ESTIMATED = "ESTIMATED_CURRENT_COST";
  static final String MARGIN_UNAVAILABLE = "UNAVAILABLE";

  private static final int TOP_LIMIT = 10;
  private static final LocalDate RETENTION_PROBE = LocalDate.of(1970, 1, 1);
  private static final ZoneId ZONE = ZoneId.systemDefault();

  private final SaleRepository saleRepo;
  private final SaleLineRepository saleLineRepo;
  private final ProductRepository productRepo;
  private final StoreRepository storeRepo;
  private final ExpenseRepository expenseRepo;
  private final ExpenseCategoryRepository categoryRepo;
  private final RolePermissionService permissionService;
  private final SubscriptionService subscriptionService;
  private final BusinessRepository businessRepo;
  private final BusinessUserRepository businessUserRepo;
  private final BusinessUserStoreRepository businessUserStoreRepo;

  public PeriodicReportService(
      SaleRepository saleRepo,
      SaleLineRepository saleLineRepo,
      ProductRepository productRepo,
      StoreRepository storeRepo,
      ExpenseRepository expenseRepo,
      ExpenseCategoryRepository categoryRepo,
      RolePermissionService permissionService,
      SubscriptionService subscriptionService,
      BusinessRepository businessRepo,
      BusinessUserRepository businessUserRepo,
      BusinessUserStoreRepository businessUserStoreRepo) {
    this.saleRepo = saleRepo;
    this.saleLineRepo = saleLineRepo;
    this.productRepo = productRepo;
    this.storeRepo = storeRepo;
    this.expenseRepo = expenseRepo;
    this.categoryRepo = categoryRepo;
    this.permissionService = permissionService;
    this.subscriptionService = subscriptionService;
    this.businessRepo = businessRepo;
    this.businessUserRepo = businessUserRepo;
    this.businessUserStoreRepo = businessUserStoreRepo;
  }

  public PeriodicReportResponse activity(
      UserPrincipal principal,
      String granularity,
      int year,
      Integer quarter,
      Integer month,
      UUID storeId) {
    if (principal == null || principal.businessId() == null) {
      throw new AccessDeniedException("Business context required");
    }
    permissionService.require(principal, Permission.REPORTS_READ);
    UUID businessId = principal.businessId();
    subscriptionService.requireFeatureReports(businessId);
    subscriptionService.requireFeatureAdvancedReports(businessId);

    LocalDate today = LocalDate.now(ZONE);
    PeriodicReportWindow.Resolved window = PeriodicReportWindow.resolve(
        granularity, year, quarter, month, today, retentionFloor(businessId));
    boolean showMargin = showGrossMargin(businessId);
    Scope scope = resolveScope(principal, storeId);

    Loaded current = loadCurrent(businessId, scope, window.periodStart(), window.periodEnd());
    Figures previous = loadRange(businessId, scope, window.comparisonStart(), window.comparisonEnd(), false);

    Long grossMargin = null;
    Long previousMargin = null;
    List<TopMarginProduct> topMargins = List.of();
    if (showMargin) {
      Map<UUID, Integer> costs = costs(productIds(current.figures(), previous));
      grossMargin = marginOf(current.figures().products, costs);
      previousMargin = marginOf(previous.products, costs);
      topMargins = topMargins(current.figures().products, costs);
    }

    Kpis kpis = kpis(current.figures(), grossMargin);
    Kpis previousKpis = kpis(previous, previousMargin);
    List<MonthPoint> months = mapMonths(
        MonthlyReportSeries.months(
            window.nominalStart(),
            window.nominalEnd(),
            current.figures().revenueByDay,
            current.figures().expenseByDay,
            current.figures().countByDay));
    List<QuarterPoint> quarters = window.granularity() == Granularity.YEAR
        ? mapQuarters(MonthlyReportSeries.quarters(toSeriesMonths(months)))
        : List.of();
    List<DayPoint> days = window.granularity() == Granularity.MONTH
        ? mapDays(
            MonthlyReportSeries.days(
                window.nominalStart(),
                window.nominalEnd(),
                current.figures().revenueByDay,
                current.figures().expenseByDay,
                current.figures().countByDay))
        : List.of();

    return new PeriodicReportResponse(
        window.granularity().name().toLowerCase(java.util.Locale.ROOT),
        window.label(),
        currency(businessId),
        window.periodStart(),
        window.periodEnd(),
        window.inProgress(),
        window.comparisonMode().name(),
        window.comparisonStart(),
        window.comparisonEnd(),
        window.retentionClamped(),
        scope.storeId(),
        scope.storeName(),
        scope.covered().stream().map(s -> new StoreRef(s.getId(), s.getName())).toList(),
        Instant.now(),
        kpis,
        comparison(kpis, previousKpis),
        months,
        days,
        quarters,
        payments(current.figures()),
        categories(businessId, current.figures()),
        topProducts(current.figures()),
        topMargins,
        storeStats(businessId, scope, window, storeId, current.slices(), kpis),
        REVENUE_BASIS,
        PROFIT_BASIS,
        showMargin ? MARGIN_ESTIMATED : MARGIN_UNAVAILABLE);
  }

  private LocalDate retentionFloor(UUID businessId) {
    LocalDate clamped = subscriptionService.clampPeriodStartToRetention(businessId, RETENTION_PROBE);
    if (clamped == null || clamped.equals(RETENTION_PROBE)) {
      return null;
    }
    return clamped;
  }

  private boolean showGrossMargin(UUID businessId) {
    return subscriptionService
        .getPlanForBusiness(businessId)
        .map(plan -> Boolean.TRUE.equals(plan.getFeatureAdvancedReports()))
        .orElse(false);
  }

  private String currency(UUID businessId) {
    return businessRepo
        .findById(businessId)
        .map(Business::getCurrency)
        .filter(value -> value != null && !value.isBlank())
        .orElse("XOF");
  }

  private Scope resolveScope(UserPrincipal principal, UUID requestedStoreId) {
    List<Store> businessStores = storeRepo.findByBusinessId(principal.businessId());
    Map<UUID, Store> byId = new HashMap<>();
    for (Store store : businessStores) {
      byId.put(store.getId(), store);
    }
    Set<UUID> assigned = assignedStoreIds(principal);
    boolean restricted = !assigned.isEmpty();
    if (requestedStoreId != null) {
      Store store = byId.get(requestedStoreId);
      if (store == null || (restricted && !assigned.contains(requestedStoreId))) {
        throw new AccessDeniedException("Boutique hors périmètre");
      }
      return new Scope(false, store.getId(), store.getName(), List.of(store));
    }
    if (!restricted) {
      return new Scope(true, null, null, List.copyOf(businessStores));
    }
    List<Store> allowed = businessStores.stream().filter(store -> assigned.contains(store.getId())).toList();
    UUID id = allowed.size() == 1 ? allowed.get(0).getId() : null;
    String name = allowed.size() == 1 ? allowed.get(0).getName() : null;
    return new Scope(false, id, name, allowed);
  }

  private Set<UUID> assignedStoreIds(UserPrincipal principal) {
    return businessUserRepo
        .findByBusinessIdAndUserId(principal.businessId(), principal.userId())
        .map(
            membership -> businessUserStoreRepo.findByBusinessUserId(membership.getId()).stream()
                .map(BusinessUserStore::getStoreId)
                .collect(java.util.stream.Collectors.toSet()))
        .orElse(Set.of());
  }

  private Loaded loadCurrent(UUID businessId, Scope scope, LocalDate start, LocalDate end) {
    if (scope.allStores()) {
      return new Loaded(loadOne(businessId, null, start, end, true), List.of());
    }
    Figures total = new Figures();
    List<StoreSlice> slices = new ArrayList<>();
    for (Store store : scope.covered()) {
      Figures one = loadOne(businessId, store.getId(), start, end, true);
      total.add(one);
      slices.add(
          new StoreSlice(
              store.getId(), store.getName(), one.revenue, one.salesCount, one.expenses));
    }
    return new Loaded(total, slices);
  }

  private Figures loadRange(
      UUID businessId, Scope scope, LocalDate start, LocalDate end, boolean details) {
    if (scope.allStores()) {
      return loadOne(businessId, null, start, end, details);
    }
    Figures total = new Figures();
    for (Store store : scope.covered()) {
      total.add(loadOne(businessId, store.getId(), start, end, details));
    }
    return total;
  }

  private Figures loadOne(
      UUID businessId, UUID storeId, LocalDate start, LocalDate end, boolean details) {
    Instant from = start.atStartOfDay(ZONE).toInstant();
    Instant to = end.plusDays(1).atStartOfDay(ZONE).toInstant();
    Figures figures = new Figures();
    figures.revenue = saleRepo.sumCompletedTotalBetween(businessId, storeId, from, to);
    figures.salesCount = saleRepo.countCompletedBetween(businessId, storeId, from, to);
    figures.expenses = storeId != null
        ? expenseRepo.sumAmountByBusinessIdAndStoreIdAndDateBetween(
            businessId, storeId, start, end)
        : expenseRepo.sumAmountByBusinessIdAndDateBetween(businessId, start, end);
    List<Object[]> productRows = saleLineRepo.aggregateProductSalesBetween(businessId, storeId, from, to);
    if (productRows != null) {
      for (Object[] row : productRows) {
        figures.addProduct(row);
      }
    }
    if (!details) {
      return figures;
    }
    addDays(
        figures.revenueByDay,
        saleRepo.sumRevenueGroupedByDayBetween(businessId, storeId, from, to));
    addDays(
        figures.countByDay,
        saleRepo.countCompletedGroupedByDayBetween(businessId, storeId, from, to));
    addDays(
        figures.expenseByDay,
        expenseRepo.sumAmountGroupedByDateBetween(businessId, storeId, start, end));
    List<Object[]> paymentRows = saleRepo.sumRevenueGroupedByPaymentMethodBetween(businessId, storeId, from, to);
    if (paymentRows != null) {
      for (Object[] row : paymentRows) {
        if (row == null || row.length < 2) {
          continue;
        }
        String method = row[0] != null ? row[0].toString() : "cash";
        figures.payments.merge(method, asLong(row[1]), Long::sum);
      }
    }
    List<Object[]> categoryRows = expenseRepo.sumAmountGroupedByCategoryBetween(businessId, storeId, start, end);
    if (categoryRows != null) {
      for (Object[] row : categoryRows) {
        if (row == null || row.length < 2 || row[0] == null) {
          continue;
        }
        figures.categories.merge((UUID) row[0], asLong(row[1]), Long::sum);
      }
    }
    return figures;
  }

  private List<StoreStats> storeStats(
      UUID businessId,
      Scope scope,
      PeriodicReportWindow.Resolved window,
      UUID requestedStoreId,
      List<StoreSlice> slices,
      Kpis kpis) {
    if (requestedStoreId != null) {
      return List.of();
    }
    if (scope.allStores()) {
      Instant from = window.periodStart().atStartOfDay(ZONE).toInstant();
      Instant to = window.periodEnd().plusDays(1).atStartOfDay(ZONE).toInstant();
      return statsFromGrouped(
          names(scope.covered()),
          saleRepo.sumRevenueAndCountByStoreIdBetween(businessId, from, to),
          expenseRepo.sumAmountGroupedByStoreIdBetween(
              businessId, window.periodStart(), window.periodEnd()),
          kpis.revenue(),
          kpis.expenses());
    }
    List<StoreStats> stats = new ArrayList<>();
    for (StoreSlice slice : slices) {
      stats.add(
          new StoreStats(
              slice.storeId(),
              slice.storeName(),
              slice.revenue(),
              slice.salesCount(),
              ReportFigures.sharePercent(kpis.revenue(), slice.revenue()),
              slice.expenses(),
              slice.revenue() - slice.expenses(),
              ReportFigures.sharePercent(kpis.expenses(), slice.expenses())));
    }
    stats.sort(
        Comparator.comparingLong(StoreStats::revenue)
            .reversed()
            .thenComparing(StoreStats::storeName, Comparator.nullsLast(String::compareTo)));
    return stats;
  }

  private List<StoreStats> statsFromGrouped(
      Map<UUID, String> storeNames,
      List<Object[]> salesRows,
      List<Object[]> expenseRows,
      long totalRevenue,
      long totalExpenses) {
    Map<UUID, long[]> salesByStore = new HashMap<>();
    if (salesRows != null) {
      for (Object[] row : salesRows) {
        if (row == null || row.length < 3 || row[0] == null) {
          continue;
        }
        salesByStore.put((UUID) row[0], new long[] { asLong(row[1]), asLong(row[2]) });
      }
    }
    Map<UUID, Long> expensesByStore = new HashMap<>();
    long unassignedExpenses = 0L;
    if (expenseRows != null) {
      for (Object[] row : expenseRows) {
        if (row == null || row.length < 2) {
          continue;
        }
        if (row[0] == null) {
          unassignedExpenses = asLong(row[1]);
        } else {
          expensesByStore.put((UUID) row[0], asLong(row[1]));
        }
      }
    }
    Set<UUID> ids = new HashSet<>();
    ids.addAll(salesByStore.keySet());
    ids.addAll(expensesByStore.keySet());
    List<StoreStats> stats = new ArrayList<>();
    for (UUID id : ids) {
      long[] sales = salesByStore.getOrDefault(id, new long[] { 0, 0 });
      long expenses = expensesByStore.getOrDefault(id, 0L);
      stats.add(
          new StoreStats(
              id,
              storeNames.getOrDefault(id, "Boutique"),
              sales[0],
              sales[1],
              ReportFigures.sharePercent(totalRevenue, sales[0]),
              expenses,
              sales[0] - expenses,
              ReportFigures.sharePercent(totalExpenses, expenses)));
    }
    if (unassignedExpenses > 0) {
      stats.add(
          new StoreStats(
              null,
              "Communes",
              0,
              0,
              0,
              unassignedExpenses,
              -unassignedExpenses,
              ReportFigures.sharePercent(totalExpenses, unassignedExpenses)));
    }
    stats.sort(
        Comparator.comparingLong(StoreStats::revenue)
            .reversed()
            .thenComparingLong(StoreStats::expenses)
            .reversed());
    return stats;
  }

  private List<PaymentShare> payments(Figures figures) {
    long total = figures.payments.values().stream().mapToLong(Long::longValue).sum();
    return figures.payments.entrySet().stream()
        .map(
            entry -> new PaymentShare(
                entry.getKey(),
                entry.getValue(),
                ReportFigures.sharePercent(total, entry.getValue())))
        .sorted(Comparator.comparingLong(PaymentShare::amount).reversed())
        .toList();
  }

  private List<CategoryShare> categories(UUID businessId, Figures figures) {
    Map<UUID, String> names = new HashMap<>();
    for (ExpenseCategory category : categoryRepo.findByBusinessIdOrderBySortOrderAsc(businessId)) {
      names.putIfAbsent(category.getId(), category.getName());
    }
    long total = figures.categories.values().stream().mapToLong(Long::longValue).sum();
    return figures.categories.entrySet().stream()
        .filter(entry -> entry.getValue() != 0)
        .map(
            entry -> new CategoryShare(
                entry.getKey(),
                names.getOrDefault(entry.getKey(), "Catégorie"),
                entry.getValue(),
                ReportFigures.sharePercent(total, entry.getValue())))
        .sorted(
            Comparator.comparingLong(CategoryShare::amount)
                .reversed()
                .thenComparing(CategoryShare::name, Comparator.nullsLast(String::compareTo)))
        .toList();
  }

  private List<TopProduct> topProducts(Figures figures) {
    return figures.products.entrySet().stream()
        .map(
            entry -> new TopProduct(
                entry.getKey().id(),
                entry.getKey().name(),
                entry.getValue()[0],
                entry.getValue()[1]))
        .sorted(
            Comparator.comparingLong(TopProduct::totalRevenue)
                .reversed()
                .thenComparing(TopProduct::productName, Comparator.nullsLast(String::compareTo)))
        .limit(TOP_LIMIT)
        .toList();
  }

  private List<TopMarginProduct> topMargins(
      Map<ProductKey, long[]> products, Map<UUID, Integer> costs) {
    return products.entrySet().stream()
        .map(
            entry -> new TopMarginProduct(
                entry.getKey().id(),
                entry.getKey().name(),
                lineMargin(entry.getKey().id(), entry.getValue(), costs)))
        .sorted(Comparator.comparingLong(TopMarginProduct::marginAmount).reversed())
        .limit(TOP_LIMIT)
        .toList();
  }

  private Map<UUID, Integer> costs(Set<UUID> productIds) {
    if (productIds.isEmpty()) {
      return Map.of();
    }
    Map<UUID, Integer> costs = new HashMap<>();
    for (Product product : productRepo.findAllById(productIds)) {
      costs.put(product.getId(), product.getCostPrice());
    }
    return costs;
  }

  private static long marginOf(Map<ProductKey, long[]> products, Map<UUID, Integer> costs) {
    long total = 0;
    for (Map.Entry<ProductKey, long[]> entry : products.entrySet()) {
      total += lineMargin(entry.getKey().id(), entry.getValue(), costs);
    }
    return total;
  }

  private static long lineMargin(UUID productId, long[] qtyAndRevenue, Map<UUID, Integer> costs) {
    Integer cost = costs.get(productId);
    long unit = cost == null ? 0 : cost;
    return qtyAndRevenue[1] - unit * qtyAndRevenue[0];
  }

  private static Set<UUID> productIds(Figures current, Figures previous) {
    Set<UUID> ids = new HashSet<>();
    current.products.keySet().forEach(key -> ids.add(key.id()));
    previous.products.keySet().forEach(key -> ids.add(key.id()));
    return ids;
  }

  private static Kpis kpis(Figures figures, Long grossMargin) {
    return new Kpis(
        figures.revenue,
        figures.expenses,
        figures.revenue - figures.expenses,
        figures.salesCount,
        ReportFigures.averageBasket(figures.revenue, figures.salesCount),
        grossMargin);
  }

  private static Comparison comparison(Kpis current, Kpis previous) {
    return new Comparison(
        previous,
        moneyDelta(current.revenue(), previous.revenue()),
        moneyDelta(current.expenses(), previous.expenses()),
        moneyDelta(current.profit(), previous.profit()),
        moneyDelta(current.salesCount(), previous.salesCount()),
        basketDelta(current.averageBasket(), previous.averageBasket()),
        current.grossMargin() == null || previous.grossMargin() == null
            ? null
            : moneyDelta(current.grossMargin(), previous.grossMargin()));
  }

  private static MoneyDelta moneyDelta(long current, long previous) {
    return new MoneyDelta(current - previous, ReportFigures.percentChange(current, previous));
  }

  private static BasketDelta basketDelta(double current, double previous) {
    double absolute = Math.round((current - previous) * 100.0) / 100.0;
    return new BasketDelta(absolute, ReportFigures.percentChange(current, previous));
  }

  private static List<MonthPoint> mapMonths(List<MonthlyReportSeries.MonthPoint> points) {
    return points.stream()
        .map(
            point -> new MonthPoint(
                point.month(),
                point.revenue(),
                point.expenses(),
                point.profit(),
                point.salesCount()))
        .toList();
  }

  private static List<DayPoint> mapDays(List<MonthlyReportSeries.DayPoint> points) {
    return points.stream()
        .map(
            point -> new DayPoint(
                point.date(),
                point.revenue(),
                point.expenses(),
                point.profit(),
                point.salesCount()))
        .toList();
  }

  private static List<MonthlyReportSeries.MonthPoint> toSeriesMonths(List<MonthPoint> points) {
    return points.stream()
        .map(
            point -> new MonthlyReportSeries.MonthPoint(
                point.month(),
                point.revenue(),
                point.expenses(),
                point.profit(),
                point.salesCount()))
        .toList();
  }

  private static List<QuarterPoint> mapQuarters(List<MonthlyReportSeries.QuarterPoint> points) {
    return points.stream()
        .map(
            point -> new QuarterPoint(
                point.quarter(),
                point.label(),
                point.revenue(),
                point.expenses(),
                point.profit(),
                point.salesCount()))
        .toList();
  }

  private static Map<UUID, String> names(List<Store> stores) {
    Map<UUID, String> names = new HashMap<>();
    for (Store store : stores) {
      names.put(store.getId(), store.getName());
    }
    return names;
  }

  private static void addDays(Map<LocalDate, Long> target, List<Object[]> rows) {
    if (rows == null) {
      return;
    }
    for (Object[] row : rows) {
      if (row == null || row.length < 2 || row[0] == null) {
        continue;
      }
      target.merge(toLocalDate(row[0]), asLong(row[1]), Long::sum);
    }
  }

  private static LocalDate toLocalDate(Object value) {
    if (value instanceof LocalDate date) {
      return date;
    }
    if (value instanceof java.sql.Date sqlDate) {
      return sqlDate.toLocalDate();
    }
    if (value instanceof java.util.Date utilDate) {
      return utilDate.toInstant().atZone(ZONE).toLocalDate();
    }
    return LocalDate.parse(value.toString());
  }

  private static long asLong(Object value) {
    return value instanceof Number number ? number.longValue() : 0L;
  }

  private record Scope(boolean allStores, UUID storeId, String storeName, List<Store> covered) {
  }

  private record StoreSlice(
      UUID storeId, String storeName, long revenue, long salesCount, long expenses) {
  }

  private record Loaded(Figures figures, List<StoreSlice> slices) {
  }

  private record ProductKey(UUID id, String name) {
  }

  private static final class Figures {
    private long revenue;
    private long salesCount;
    private long expenses;
    private final Map<LocalDate, Long> revenueByDay = new HashMap<>();
    private final Map<LocalDate, Long> expenseByDay = new HashMap<>();
    private final Map<LocalDate, Long> countByDay = new HashMap<>();
    private final Map<String, Long> payments = new HashMap<>();
    private final Map<UUID, Long> categories = new HashMap<>();
    private final Map<ProductKey, long[]> products = new HashMap<>();

    private void add(Figures other) {
      revenue += other.revenue;
      salesCount += other.salesCount;
      expenses += other.expenses;
      other.revenueByDay.forEach((day, amount) -> revenueByDay.merge(day, amount, Long::sum));
      other.expenseByDay.forEach((day, amount) -> expenseByDay.merge(day, amount, Long::sum));
      other.countByDay.forEach((day, amount) -> countByDay.merge(day, amount, Long::sum));
      other.payments.forEach((method, amount) -> payments.merge(method, amount, Long::sum));
      other.categories.forEach((id, amount) -> categories.merge(id, amount, Long::sum));
      other.products.forEach(
          (key, qtyAndRevenue) -> products.merge(
              key,
              new long[] { qtyAndRevenue[0], qtyAndRevenue[1] },
              (left, right) -> {
                left[0] += right[0];
                left[1] += right[1];
                return left;
              }));
    }

    private void addProduct(Object[] row) {
      if (row == null || row.length < 4 || row[0] == null) {
        return;
      }
      String name = row[1] == null ? "" : row[1].toString();
      products.merge(
          new ProductKey((UUID) row[0], name),
          new long[] { asLong(row[2]), asLong(row[3]) },
          (left, right) -> {
            left[0] += right[0];
            left[1] += right[1];
            return left;
          });
    }
  }
}
