package com.ecom360.admin.application.service;

import com.ecom360.admin.application.dto.AdminRevenueResponse;
import com.ecom360.admin.application.dto.AdminStatsResponse;
import com.ecom360.identity.domain.model.DemoRequest;
import com.ecom360.identity.domain.model.User;
import com.ecom360.identity.domain.repository.DemoRequestRepository;
import com.ecom360.identity.domain.repository.UserRepository;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.sales.domain.repository.SaleRepository;
import com.ecom360.shared.domain.exception.AccessDeniedException;
import com.ecom360.store.domain.repository.StoreRepository;
import com.ecom360.tenant.domain.model.Business;
import com.ecom360.tenant.domain.model.BusinessUser;
import com.ecom360.tenant.domain.model.Plan;
import com.ecom360.tenant.domain.model.Subscription;
import com.ecom360.tenant.domain.repository.BusinessRepository;
import com.ecom360.tenant.domain.repository.BusinessUserRepository;
import com.ecom360.tenant.domain.repository.PlanRepository;
import com.ecom360.tenant.domain.repository.SubscriptionRepository;
import com.ecom360.tenant.payment.domain.repository.SubscriptionPaymentIntentRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class AdminStatsService {

  private static final String CURRENCY = "XOF";
  private static final String PAID = "paid";
  private static final String PENDING = "pending";
  private static final String FAILED = "failed";

  private final BusinessRepository businessRepository;
  private final UserRepository userRepository;
  private final StoreRepository storeRepository;
  private final SaleRepository saleRepository;
  private final SubscriptionRepository subscriptionRepository;
  private final PlanRepository planRepository;
  private final BusinessUserRepository businessUserRepository;
  private final DemoRequestRepository demoRequestRepository;
  private final SubscriptionPaymentIntentRepository paymentIntentRepository;

  public AdminStatsService(
      BusinessRepository businessRepository,
      UserRepository userRepository,
      StoreRepository storeRepository,
      SaleRepository saleRepository,
      SubscriptionRepository subscriptionRepository,
      PlanRepository planRepository,
      BusinessUserRepository businessUserRepository,
      DemoRequestRepository demoRequestRepository,
      SubscriptionPaymentIntentRepository paymentIntentRepository) {
    this.businessRepository = businessRepository;
    this.userRepository = userRepository;
    this.storeRepository = storeRepository;
    this.saleRepository = saleRepository;
    this.subscriptionRepository = subscriptionRepository;
    this.planRepository = planRepository;
    this.businessUserRepository = businessUserRepository;
    this.demoRequestRepository = demoRequestRepository;
    this.paymentIntentRepository = paymentIntentRepository;
  }

  public AdminStatsResponse getStats(UserPrincipal p, Instant from, Instant to) {
    requirePlatformAdmin(p);
    Instant[] range = resolveRange(from, to);
    Instant periodFrom = range[0];
    Instant periodTo = range[1];
    long durationMs = Math.max(1L, periodTo.toEpochMilli() - periodFrom.toEpochMilli());
    Instant prevFrom = periodFrom.minusMillis(durationMs);
    Instant prevTo = periodFrom;

    long businessesCount = businessRepository.count();
    long usersCount = userRepository.count();
    long storesCount = storeRepository.count();
    long activeBusinessesCount = businessRepository.countByStatusNot("suspended");
    long pendingDemoRequestsCount = demoRequestRepository.countByStatus(DemoRequest.STATUS_PENDING);

    List<Object[]> revenueByBusiness =
        saleRepository.sumTotalByBusinessIdBetween(periodFrom, periodTo);
    long merchantRevenue =
        revenueByBusiness.stream().mapToLong(row -> ((Number) row[1]).longValue()).sum();
    List<Object[]> prevMerchantRows = saleRepository.sumTotalByBusinessIdBetween(prevFrom, prevTo);
    long previousPeriodMerchantRevenue =
        prevMerchantRows.stream().mapToLong(row -> ((Number) row[1]).longValue()).sum();

    Map<UUID, Long> revenueMap =
        revenueByBusiness.stream()
            .collect(Collectors.toMap(row -> (UUID) row[0], row -> ((Number) row[1]).longValue()));

    List<Subscription> accessGranting =
        subscriptionRepository.findAll().stream().filter(Subscription::isActive).toList();
    long activeSubscriptionsCount = accessGranting.stream().filter(s -> !s.isTrialing()).count();
    long mrr = computeMrr(accessGranting);

    long saasCollected = paymentIntentRepository.sumPaidAmountBetween(PAID, periodFrom, periodTo);
    long previousPeriodCollected =
        paymentIntentRepository.sumPaidAmountBetween(PAID, prevFrom, prevTo);
    long saasOutstanding =
        paymentIntentRepository.sumAmountByStatusCreatedBetween(PENDING, periodFrom, periodTo);
    long failedPaymentsAmount =
        paymentIntentRepository.sumAmountByStatusCreatedBetween(FAILED, periodFrom, periodTo);
    long failedPaymentsCount =
        paymentIntentRepository.countByStatusCreatedBetween(FAILED, periodFrom, periodTo);
    long successfulPaymentsCount =
        paymentIntentRepository.countPaidBetween(PAID, periodFrom, periodTo);
    long paymentAttemptsCount = paymentIntentRepository.countCreatedBetween(periodFrom, periodTo);

    List<AdminStatsResponse.PlanCount> planDistribution =
        computePlanDistribution(accessGranting, (int) businessesCount);
    List<AdminStatsResponse.TopBusiness> topBusinesses = computeTopBusinesses(revenueMap);

    return new AdminStatsResponse(
        businessesCount,
        usersCount,
        storesCount,
        merchantRevenue,
        planDistribution,
        topBusinesses,
        activeBusinessesCount,
        pendingDemoRequestsCount,
        activeSubscriptionsCount,
        mrr,
        saasCollected,
        saasOutstanding,
        failedPaymentsCount,
        failedPaymentsAmount,
        successfulPaymentsCount,
        paymentAttemptsCount,
        previousPeriodCollected,
        previousPeriodMerchantRevenue,
        CURRENCY,
        periodFrom,
        periodTo,
        Instant.now());
  }

  public AdminRevenueResponse getRevenue(UserPrincipal p, Instant from, Instant to) {
    requirePlatformAdmin(p);
    Instant[] range = resolveRange(from, to);
    Instant periodFrom = range[0];
    Instant periodTo = range[1];

    Map<LocalDate, Long> collected =
        toDayMap(paymentIntentRepository.sumPaidByDay(periodFrom, periodTo));
    Map<LocalDate, Long> outstanding =
        toDayMap(paymentIntentRepository.sumByStatusCreatedByDay(PENDING, periodFrom, periodTo));
    Map<LocalDate, Long> failed =
        toDayMap(paymentIntentRepository.sumByStatusCreatedByDay(FAILED, periodFrom, periodTo));

    List<AdminRevenueResponse.Point> points = new ArrayList<>();
    LocalDate start = LocalDate.ofInstant(periodFrom, ZoneOffset.UTC);
    LocalDate end = LocalDate.ofInstant(periodTo.minusMillis(1), ZoneOffset.UTC);
    for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
      points.add(
          new AdminRevenueResponse.Point(
              d,
              collected.getOrDefault(d, 0L),
              outstanding.getOrDefault(d, 0L),
              failed.getOrDefault(d, 0L)));
    }
    return new AdminRevenueResponse(CURRENCY, periodFrom, periodTo, points);
  }

  private long computeMrr(List<Subscription> accessGranting) {
    Map<UUID, Plan> plans =
        planRepository.findAll().stream().collect(Collectors.toMap(Plan::getId, plan -> plan));
    long mrr = 0;
    for (Subscription sub : accessGranting) {
      if (sub.isTrialing()) {
        continue;
      }
      Plan plan = plans.get(sub.getPlanId());
      if (plan == null) {
        continue;
      }
      if ("yearly".equalsIgnoreCase(sub.getBillingCycle())) {
        mrr += Math.round(plan.getPriceYearly() / 12.0);
      } else {
        mrr += plan.getPriceMonthly();
      }
    }
    return mrr;
  }

  private List<AdminStatsResponse.PlanCount> computePlanDistribution(
      List<Subscription> accessGranting, int totalBusinesses) {
    if (totalBusinesses == 0) {
      return List.of();
    }
    Map<UUID, Plan> plans =
        planRepository.findAll().stream().collect(Collectors.toMap(Plan::getId, plan -> plan));
    Map<String, Integer> byPlan = new HashMap<>();
    for (Subscription sub : accessGranting) {
      Plan plan = plans.get(sub.getPlanId());
      String name = plan != null ? plan.getName() : "—";
      byPlan.merge(name, 1, Integer::sum);
    }
    return byPlan.entrySet().stream()
        .map(
            e -> {
              int pct = (int) Math.round(100.0 * e.getValue() / totalBusinesses);
              return new AdminStatsResponse.PlanCount(e.getKey(), e.getValue(), pct);
            })
        .sorted((a, b) -> Integer.compare(b.count(), a.count()))
        .toList();
  }

  private List<AdminStatsResponse.TopBusiness> computeTopBusinesses(Map<UUID, Long> revenueMap) {
    List<UUID> topBizIds =
        revenueMap.entrySet().stream()
            .sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
            .limit(5)
            .map(Map.Entry::getKey)
            .toList();
    if (topBizIds.isEmpty()) {
      List<Business> recent =
          businessRepository
              .findAllByOrderByCreatedAtDesc(org.springframework.data.domain.PageRequest.of(0, 5))
              .getContent();
      topBizIds = recent.stream().map(Business::getId).toList();
    }

    Map<UUID, String> ownerMap = loadOwners(topBizIds);
    Map<UUID, Subscription> subMap = loadLatestAccessSubscriptions(topBizIds);
    Map<UUID, Plan> plans =
        planRepository.findAll().stream().collect(Collectors.toMap(Plan::getId, plan -> plan));
    Map<UUID, Integer> storesMap =
        topBizIds.stream()
            .collect(
                Collectors.toMap(
                    id -> id, id -> storeRepository.findByBusinessIdAndIsActive(id, true).size()));

    List<AdminStatsResponse.TopBusiness> result = new ArrayList<>();
    for (UUID bizId : topBizIds) {
      Business b = businessRepository.findById(bizId).orElse(null);
      if (b == null) {
        continue;
      }
      long revenue = revenueMap.getOrDefault(bizId, 0L);
      Subscription sub = subMap.get(bizId);
      Plan plan = sub != null ? plans.get(sub.getPlanId()) : null;
      long subscriptionAmount = 0;
      if (plan != null && sub != null) {
        subscriptionAmount =
            "yearly".equalsIgnoreCase(sub.getBillingCycle())
                ? plan.getPriceYearly()
                : plan.getPriceMonthly();
      }
      result.add(
          new AdminStatsResponse.TopBusiness(
              b.getName(),
              ownerMap.getOrDefault(bizId, "—"),
              revenue,
              storesMap.getOrDefault(bizId, 0),
              plan != null ? plan.getName() : "—",
              bizId,
              subscriptionAmount,
              sub != null ? sub.getStatus() : "—"));
    }
    return result;
  }

  private Map<UUID, String> loadOwners(List<UUID> bizIds) {
    return bizIds.stream()
        .flatMap(
            bizId ->
                businessUserRepository.findByBusinessIdOrderByCreatedAtWithRole(bizId).stream()
                    .filter(bu -> "PROPRIETAIRE".equalsIgnoreCase(bu.getBusinessRole().getCode()))
                    .findFirst()
                    .stream())
        .collect(
            Collectors.toMap(
                BusinessUser::getBusinessId,
                bu -> {
                  User u = userRepository.findById(bu.getUserId()).orElse(null);
                  return u != null ? u.getFullName() : "—";
                },
                (a, b) -> a));
  }

  private Map<UUID, Subscription> loadLatestAccessSubscriptions(List<UUID> bizIds) {
    Map<UUID, Subscription> result = new HashMap<>();
    for (UUID bizId : bizIds) {
      Optional<Subscription> sub =
          subscriptionRepository.findFirstByBusinessIdAndStatusInOrderByCreatedAtDesc(
              bizId, List.of("active", "trialing"));
      sub.ifPresent(s -> result.put(bizId, s));
    }
    return result;
  }

  private static Instant[] resolveRange(Instant from, Instant to) {
    Instant end = to != null ? to : Instant.now();
    Instant start = from != null ? from : end.minus(30, ChronoUnit.DAYS);
    if (!start.isBefore(end)) {
      start = end.minus(30, ChronoUnit.DAYS);
    }
    return new Instant[] {start, end};
  }

  private static Map<LocalDate, Long> toDayMap(List<Object[]> rows) {
    Map<LocalDate, Long> map = new HashMap<>();
    if (rows == null) {
      return map;
    }
    for (Object[] row : rows) {
      if (row == null || row.length < 2 || row[0] == null) {
        continue;
      }
      LocalDate date;
      if (row[0] instanceof LocalDate localDate) {
        date = localDate;
      } else if (row[0] instanceof java.sql.Date sqlDate) {
        date = sqlDate.toLocalDate();
      } else {
        date = LocalDate.parse(row[0].toString());
      }
      map.put(date, ((Number) row[1]).longValue());
    }
    return map;
  }

  private static void requirePlatformAdmin(UserPrincipal p) {
    if (p == null || !p.isPlatformAdmin()) {
      throw new AccessDeniedException("Platform admin only");
    }
  }
}
