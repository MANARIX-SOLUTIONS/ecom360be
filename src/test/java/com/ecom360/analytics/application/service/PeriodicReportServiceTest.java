package com.ecom360.analytics.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ecom360.analytics.application.dto.PeriodicReportResponse;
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
import com.ecom360.tenant.domain.model.BusinessRole;
import com.ecom360.tenant.domain.model.BusinessUser;
import com.ecom360.tenant.domain.model.BusinessUserStore;
import com.ecom360.tenant.domain.model.Plan;
import com.ecom360.tenant.domain.repository.BusinessRepository;
import com.ecom360.tenant.domain.repository.BusinessUserRepository;
import com.ecom360.tenant.domain.repository.BusinessUserStoreRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PeriodicReportServiceTest {

        private static final ZoneId ZONE = ZoneId.systemDefault();

        @Mock
        private SaleRepository saleRepo;
        @Mock
        private SaleLineRepository saleLineRepo;
        @Mock
        private ProductRepository productRepo;
        @Mock
        private StoreRepository storeRepo;
        @Mock
        private ExpenseRepository expenseRepo;
        @Mock
        private ExpenseCategoryRepository categoryRepo;
        @Mock
        private RolePermissionService permissionService;
        @Mock
        private SubscriptionService subscriptionService;
        @Mock
        private BusinessRepository businessRepo;
        @Mock
        private BusinessUserRepository businessUserRepo;
        @Mock
        private BusinessUserStoreRepository businessUserStoreRepo;
        @Mock
        private Plan plan;
        @Mock
        private Business business;
        @Mock
        private Product product;

        private final UUID businessId = UUID.randomUUID();
        private final UUID userId = UUID.randomUUID();
        private final UUID roleId = UUID.randomUUID();
        private final UUID storeId = UUID.randomUUID();
        private final UUID productId = UUID.randomUUID();
        private final UUID categoryId = UUID.randomUUID();

        private PeriodicReportService service;
        private UserPrincipal principal;
        private Store store;
        private int closedYear;

        @BeforeEach
        void setUp() {
                service = new PeriodicReportService(
                                saleRepo,
                                saleLineRepo,
                                productRepo,
                                storeRepo,
                                expenseRepo,
                                categoryRepo,
                                permissionService,
                                subscriptionService,
                                businessRepo,
                                businessUserRepo,
                                businessUserStoreRepo);
                principal = new UserPrincipal(userId, "owner@mina.test", businessId, "PROPRIETAIRE", roleId, false);
                store = Store.create(businessId, "Mina Bio", null, null);
                store.setId(storeId);
                closedYear = LocalDate.now(ZONE).getYear() - 1;

                lenient()
                                .when(subscriptionService.clampPeriodStartToRetention(eq(businessId), any()))
                                .thenAnswer(invocation -> invocation.getArgument(1));
                lenient()
                                .when(subscriptionService.getPlanForBusiness(businessId))
                                .thenReturn(Optional.of(plan));
                lenient().when(plan.getFeatureAdvancedReports()).thenReturn(true);
                lenient().when(businessRepo.findById(businessId)).thenReturn(Optional.of(business));
                lenient().when(business.getCurrency()).thenReturn("XOF");
                lenient().when(storeRepo.findByBusinessId(businessId)).thenReturn(List.of(store));
                lenient()
                                .when(businessUserRepo.findByBusinessIdAndUserId(businessId, userId))
                                .thenReturn(Optional.empty());
        }

        @Test
        void closedYearReportsDeltasSharesAndCompletedSalesOnly() {
                LocalDate day = LocalDate.of(closedYear, 3, 10);
                when(saleRepo.sumCompletedTotalBetween(eq(businessId), eq(storeId), any(), any()))
                                .thenAnswer(invocation -> yearOf(invocation.getArgument(2)) == closedYear ? 200L
                                                : 100L);
                when(saleRepo.countCompletedBetween(eq(businessId), eq(storeId), any(), any()))
                                .thenAnswer(invocation -> yearOf(invocation.getArgument(2)) == closedYear ? 4L : 2L);
                when(expenseRepo.sumAmountByBusinessIdAndStoreIdAndDateBetween(
                                eq(businessId), eq(storeId), any(), any()))
                                .thenAnswer(invocation -> startYear(invocation.getArgument(2)) == closedYear ? 50L
                                                : 25L);
                when(saleLineRepo.aggregateProductSalesBetween(eq(businessId), eq(storeId), any(), any()))
                                .thenAnswer(
                                                invocation -> yearOf(invocation.getArgument(2)) == closedYear
                                                                ? List.<Object[]>of(new Object[] { productId, "Riz", 2L,
                                                                                200L })
                                                                : List.of());
                when(saleRepo.sumRevenueGroupedByDayBetween(eq(businessId), eq(storeId), any(), any()))
                                .thenReturn(List.<Object[]>of(new Object[] { day, 200L }));
                when(saleRepo.countCompletedGroupedByDayBetween(eq(businessId), eq(storeId), any(), any()))
                                .thenReturn(List.<Object[]>of(new Object[] { day, 4L }));
                when(expenseRepo.sumAmountGroupedByDateBetween(eq(businessId), eq(storeId), any(), any()))
                                .thenReturn(List.<Object[]>of(new Object[] { day, 50L }));
                when(saleRepo.sumRevenueGroupedByPaymentMethodBetween(
                                eq(businessId), eq(storeId), any(), any()))
                                .thenReturn(List.<Object[]>of(new Object[] { "wave", 50L },
                                                new Object[] { "cash", 150L }));
                when(expenseRepo.sumAmountGroupedByCategoryBetween(eq(businessId), eq(storeId), any(), any()))
                                .thenReturn(List.<Object[]>of(new Object[] { categoryId, 50L }));
                ExpenseCategory category = new ExpenseCategory();
                category.setId(categoryId);
                category.setName("Loyer");
                when(categoryRepo.findByBusinessIdOrderBySortOrderAsc(businessId))
                                .thenReturn(List.of(category));
                when(product.getId()).thenReturn(productId);
                when(product.getCostPrice()).thenReturn(40);
                when(productRepo.findAllById(any())).thenReturn(List.of(product));

                PeriodicReportResponse report = service.activity(principal, "year", closedYear, null, null, storeId);

                assertThat(report.granularity()).isEqualTo("year");
                assertThat(report.label()).isEqualTo(Integer.toString(closedYear));
                assertThat(report.currency()).isEqualTo("XOF");
                assertThat(report.comparisonMode()).isEqualTo("FULL");
                assertThat(report.storeId()).isEqualTo(storeId);
                assertThat(report.storeName()).isEqualTo("Mina Bio");
                assertThat(report.stores()).isEmpty();
                assertThat(report.revenueBasis()).isEqualTo("COMPLETED_SALES_TTC");
                assertThat(report.profitBasis()).isEqualTo("REVENUE_MINUS_EXPENSES");
                assertThat(report.marginBasis()).isEqualTo("ESTIMATED_CURRENT_COST");

                assertThat(report.kpis().revenue()).isEqualTo(200);
                assertThat(report.kpis().expenses()).isEqualTo(50);
                assertThat(report.kpis().profit()).isEqualTo(150);
                assertThat(report.kpis().salesCount()).isEqualTo(4);
                assertThat(report.kpis().averageBasket()).isEqualTo(50.0);
                assertThat(report.kpis().grossMargin()).isEqualTo(120);

                assertThat(report.comparison().revenue().absolute()).isEqualTo(100);
                assertThat(report.comparison().revenue().percent()).isEqualTo(100.0);
                assertThat(report.comparison().expenses().percent()).isEqualTo(100.0);
                assertThat(report.comparison().profit().absolute()).isEqualTo(75);
                assertThat(report.comparison().salesCount().percent()).isEqualTo(100.0);
                assertThat(report.comparison().averageBasket().absolute()).isEqualTo(0);
                assertThat(report.comparison().averageBasket().percent()).isEqualTo(0.0);
                assertThat(report.comparison().grossMargin().absolute()).isEqualTo(120);
                assertThat(report.comparison().grossMargin().percent()).isEqualTo(100.0);

                assertThat(report.payments())
                                .extracting(PeriodicReportResponse.PaymentShare::method)
                                .containsExactly("cash", "wave");
                assertThat(report.payments().get(0).sharePercent()).isEqualTo(75.0);
                assertThat(report.payments().get(1).sharePercent()).isEqualTo(25.0);
                assertThat(report.expensesByCategory()).hasSize(1);
                assertThat(report.expensesByCategory().get(0).name()).isEqualTo("Loyer");
                assertThat(report.expensesByCategory().get(0).sharePercent()).isEqualTo(100.0);
                assertThat(report.topProducts()).hasSize(1);
                assertThat(report.topMarginProducts())
                                .extracting(PeriodicReportResponse.TopMarginProduct::marginAmount)
                                .containsExactly(120L);

                assertThat(report.months()).hasSize(12);
                PeriodicReportResponse.MonthPoint march = report.months().stream()
                                .filter(point -> point.month().endsWith("-03"))
                                .findFirst()
                                .orElseThrow();
                assertThat(march.revenue()).isEqualTo(200);
                assertThat(march.expenses()).isEqualTo(50);
                assertThat(march.profit()).isEqualTo(150);
                assertThat(march.salesCount()).isEqualTo(4);
                assertThat(
                                report.months().stream()
                                                .filter(point -> point.month().endsWith("-04"))
                                                .findFirst()
                                                .orElseThrow()
                                                .revenue())
                                .isZero();
                assertThat(report.quarters()).hasSize(4);
                assertThat(report.quarters().get(0).revenue()).isEqualTo(200);
                assertThat(report.quarters().get(0).profit()).isEqualTo(150);
                assertThat(report.quarters().get(1).revenue()).isZero();
                assertThat(report.days()).isEmpty();

                verify(permissionService).require(principal, Permission.REPORTS_READ);
                verify(subscriptionService).requireFeatureReports(businessId);
                verify(subscriptionService).requireFeatureAdvancedReports(businessId);
                verify(saleRepo, never()).countByBusinessIdAndCreatedAtBetween(any(), any(), any());
                verify(saleRepo, times(2)).sumCompletedTotalBetween(eq(businessId), eq(storeId), any(), any());
                verify(saleRepo, times(2)).countCompletedBetween(eq(businessId), eq(storeId), any(), any());
        }

        @Test
        void grossMarginStaysEmptyWithoutAdvancedReports() {
                when(plan.getFeatureAdvancedReports()).thenReturn(false);
                stubEmptyMovement();

                PeriodicReportResponse report = service.activity(principal, "year", closedYear, null, null, storeId);

                assertThat(report.kpis().grossMargin()).isNull();
                assertThat(report.comparison().grossMargin()).isNull();
                assertThat(report.topMarginProducts()).isEmpty();
                assertThat(report.marginBasis()).isEqualTo("UNAVAILABLE");
        }

        @Test
        void monthDetailsOneMonthOfTheYearDayByDay() {
                LocalDate day = LocalDate.of(closedYear, 3, 10);
                when(saleRepo.sumCompletedTotalBetween(eq(businessId), eq(storeId), any(), any()))
                                .thenAnswer(invocation -> yearOf(invocation.getArgument(2)) == closedYear ? 200L
                                                : 100L);
                when(saleRepo.countCompletedBetween(eq(businessId), eq(storeId), any(), any()))
                                .thenAnswer(invocation -> yearOf(invocation.getArgument(2)) == closedYear ? 4L : 2L);
                when(expenseRepo.sumAmountByBusinessIdAndStoreIdAndDateBetween(
                                eq(businessId), eq(storeId), any(), any()))
                                .thenAnswer(invocation -> startYear(invocation.getArgument(2)) == closedYear ? 50L
                                                : 25L);
                when(saleLineRepo.aggregateProductSalesBetween(eq(businessId), eq(storeId), any(), any()))
                                .thenReturn(List.of());
                when(saleRepo.sumRevenueGroupedByDayBetween(eq(businessId), eq(storeId), any(), any()))
                                .thenReturn(List.<Object[]>of(new Object[] { day, 200L }));
                when(saleRepo.countCompletedGroupedByDayBetween(eq(businessId), eq(storeId), any(), any()))
                                .thenReturn(List.<Object[]>of(new Object[] { day, 4L }));
                when(expenseRepo.sumAmountGroupedByDateBetween(eq(businessId), eq(storeId), any(), any()))
                                .thenReturn(List.<Object[]>of(new Object[] { day, 50L }));
                when(saleRepo.sumRevenueGroupedByPaymentMethodBetween(
                                eq(businessId), eq(storeId), any(), any()))
                                .thenReturn(List.of());
                when(expenseRepo.sumAmountGroupedByCategoryBetween(eq(businessId), eq(storeId), any(), any()))
                                .thenReturn(List.of());
                when(categoryRepo.findByBusinessIdOrderBySortOrderAsc(businessId)).thenReturn(List.of());

                PeriodicReportResponse report = service.activity(principal, "month", closedYear, null, 3, storeId);

                assertThat(report.granularity()).isEqualTo("month");
                assertThat(report.label()).isEqualTo("Mars " + closedYear);
                assertThat(report.comparisonMode()).isEqualTo("FULL");
                assertThat(report.periodStart()).isEqualTo(LocalDate.of(closedYear, 3, 1));
                assertThat(report.periodEnd()).isEqualTo(LocalDate.of(closedYear, 3, 31));
                assertThat(report.comparisonStart()).isEqualTo(LocalDate.of(closedYear - 1, 3, 1));
                assertThat(report.comparisonEnd()).isEqualTo(LocalDate.of(closedYear - 1, 3, 31));
                assertThat(report.months()).hasSize(1);
                assertThat(report.quarters()).isEmpty();
                assertThat(report.days()).hasSize(31);
                PeriodicReportResponse.DayPoint detailed = report.days().stream()
                                .filter(point -> point.date().endsWith("-03-10"))
                                .findFirst()
                                .orElseThrow();
                assertThat(detailed.revenue()).isEqualTo(200);
                assertThat(detailed.expenses()).isEqualTo(50);
                assertThat(detailed.profit()).isEqualTo(150);
                assertThat(detailed.salesCount()).isEqualTo(4);
                assertThat(report.days().get(0).revenue()).isZero();
                assertThat(report.kpis().revenue()).isEqualTo(200);
                assertThat(report.comparison().revenue().percent()).isEqualTo(100.0);
        }

        @Test
        void advancedPlanIsRequired() {
                doThrow(new AccessDeniedException("plan"))
                                .when(subscriptionService)
                                .requireFeatureAdvancedReports(businessId);

                assertThatThrownBy(() -> service.activity(principal, "year", closedYear, null, null, storeId))
                                .isInstanceOf(AccessDeniedException.class);
        }

        @Test
        void storeOutsideTheBusinessIsRejected() {
                assertThatThrownBy(
                                () -> service.activity(principal, "year", closedYear, null, null, UUID.randomUUID()))
                                .isInstanceOf(AccessDeniedException.class)
                                .hasMessageContaining("périmètre");
        }

        @Test
        void assignedUserCannotReadAnotherStore() {
                UUID otherStoreId = UUID.randomUUID();
                Store other = Store.create(businessId, "Autre", null, null);
                other.setId(otherStoreId);
                UUID membershipId = UUID.randomUUID();
                BusinessUser membership = BusinessUser.create(businessId, userId,
                                org.mockito.Mockito.mock(BusinessRole.class));
                membership.setId(membershipId);
                when(storeRepo.findByBusinessId(businessId)).thenReturn(List.of(store, other));
                when(businessUserRepo.findByBusinessIdAndUserId(businessId, userId))
                                .thenReturn(Optional.of(membership));
                when(businessUserStoreRepo.findByBusinessUserId(membershipId))
                                .thenReturn(List.of(BusinessUserStore.create(membershipId, storeId)));

                assertThatThrownBy(
                                () -> service.activity(principal, "quarter", closedYear, 1, null, otherStoreId))
                                .isInstanceOf(AccessDeniedException.class)
                                .hasMessageContaining("périmètre");
        }

        @Test
        void businessContextIsRequired() {
                UserPrincipal outsider = new UserPrincipal(userId, "a@b.c", null, "CAISSIER", roleId, false);

                assertThatThrownBy(() -> service.activity(outsider, "year", closedYear, null, null, null))
                                .isInstanceOf(AccessDeniedException.class)
                                .hasMessageContaining("Business context");
        }

        private void stubEmptyMovement() {
                when(saleRepo.sumCompletedTotalBetween(eq(businessId), eq(storeId), any(), any()))
                                .thenReturn(0L);
                when(saleRepo.countCompletedBetween(eq(businessId), eq(storeId), any(), any())).thenReturn(0L);
                when(expenseRepo.sumAmountByBusinessIdAndStoreIdAndDateBetween(
                                eq(businessId), eq(storeId), any(), any()))
                                .thenReturn(0L);
                when(saleLineRepo.aggregateProductSalesBetween(eq(businessId), eq(storeId), any(), any()))
                                .thenReturn(List.of());
                when(saleRepo.sumRevenueGroupedByDayBetween(eq(businessId), eq(storeId), any(), any()))
                                .thenReturn(List.of());
                when(saleRepo.countCompletedGroupedByDayBetween(eq(businessId), eq(storeId), any(), any()))
                                .thenReturn(List.of());
                when(expenseRepo.sumAmountGroupedByDateBetween(eq(businessId), eq(storeId), any(), any()))
                                .thenReturn(List.of());
                when(saleRepo.sumRevenueGroupedByPaymentMethodBetween(
                                eq(businessId), eq(storeId), any(), any()))
                                .thenReturn(List.of());
                when(expenseRepo.sumAmountGroupedByCategoryBetween(eq(businessId), eq(storeId), any(), any()))
                                .thenReturn(List.of());
                when(categoryRepo.findByBusinessIdOrderBySortOrderAsc(businessId)).thenReturn(List.of());
        }

        private static int yearOf(Instant instant) {
                return instant.atZone(ZONE).toLocalDate().getYear();
        }

        private static int startYear(LocalDate date) {
                return date.getYear();
        }
}
