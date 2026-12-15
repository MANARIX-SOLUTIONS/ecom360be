package com.ecom360.analytics.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ecom360.analytics.application.PeriodicReportWindow.ComparisonMode;
import com.ecom360.analytics.application.PeriodicReportWindow.Granularity;
import com.ecom360.shared.domain.exception.BusinessRuleException;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class PeriodicReportWindowTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 12, 15);

  @Test
  void closedQuarterComparesToPreviousFullQuarter() {
    PeriodicReportWindow.Resolved window = PeriodicReportWindow.resolve("quarter", 2025, 2, TODAY, null);

    assertThat(window.granularity()).isEqualTo(Granularity.QUARTER);
    assertThat(window.label()).isEqualTo("T2 2025");
    assertThat(window.periodStart()).isEqualTo(LocalDate.of(2025, 4, 1));
    assertThat(window.periodEnd()).isEqualTo(LocalDate.of(2025, 6, 30));
    assertThat(window.inProgress()).isFalse();
    assertThat(window.comparisonMode()).isEqualTo(ComparisonMode.FULL);
    assertThat(window.comparisonStart()).isEqualTo(LocalDate.of(2025, 1, 1));
    assertThat(window.comparisonEnd()).isEqualTo(LocalDate.of(2025, 3, 31));
    assertThat(window.retentionClamped()).isFalse();
  }

  @Test
  void quarterEndingTodayIsClosed() {
    PeriodicReportWindow.Resolved window = PeriodicReportWindow.resolve("quarter", 2026, 1, LocalDate.of(2026, 3, 31),
        null);

    assertThat(window.inProgress()).isFalse();
    assertThat(window.comparisonMode()).isEqualTo(ComparisonMode.FULL);
    assertThat(window.periodEnd()).isEqualTo(LocalDate.of(2026, 3, 31));
    assertThat(window.comparisonStart()).isEqualTo(LocalDate.of(2025, 10, 1));
    assertThat(window.comparisonEnd()).isEqualTo(LocalDate.of(2025, 12, 31));
  }

  @Test
  void openQuarterUsesSameElapsedDays() {
    PeriodicReportWindow.Resolved window = PeriodicReportWindow.resolve("QUARTER", 2026, 4, TODAY, null);

    assertThat(window.inProgress()).isTrue();
    assertThat(window.comparisonMode()).isEqualTo(ComparisonMode.SAME_ELAPSED);
    assertThat(window.periodStart()).isEqualTo(LocalDate.of(2026, 10, 1));
    assertThat(window.periodEnd()).isEqualTo(TODAY);
    assertThat(window.comparisonStart()).isEqualTo(LocalDate.of(2026, 7, 1));
    assertThat(window.comparisonEnd()).isEqualTo(LocalDate.of(2026, 9, 14));
    assertThat(window.nominalEnd()).isEqualTo(LocalDate.of(2026, 12, 31));
  }

  @Test
  void openYearMatchesSameCalendarSpanLastYear() {
    PeriodicReportWindow.Resolved window = PeriodicReportWindow.resolve("year", 2026, null, TODAY, null);

    assertThat(window.granularity()).isEqualTo(Granularity.YEAR);
    assertThat(window.quarter()).isNull();
    assertThat(window.label()).isEqualTo("2026");
    assertThat(window.periodStart()).isEqualTo(LocalDate.of(2026, 1, 1));
    assertThat(window.periodEnd()).isEqualTo(TODAY);
    assertThat(window.comparisonMode()).isEqualTo(ComparisonMode.SAME_ELAPSED);
    assertThat(window.comparisonStart()).isEqualTo(LocalDate.of(2025, 1, 1));
    assertThat(window.comparisonEnd()).isEqualTo(LocalDate.of(2025, 12, 15));
  }

  @Test
  void closedYearComparesToPreviousFullYear() {
    PeriodicReportWindow.Resolved window = PeriodicReportWindow.resolve("year", 2025, 3, TODAY, null);

    assertThat(window.comparisonMode()).isEqualTo(ComparisonMode.FULL);
    assertThat(window.periodStart()).isEqualTo(LocalDate.of(2025, 1, 1));
    assertThat(window.periodEnd()).isEqualTo(LocalDate.of(2025, 12, 31));
    assertThat(window.comparisonStart()).isEqualTo(LocalDate.of(2024, 1, 1));
    assertThat(window.comparisonEnd()).isEqualTo(LocalDate.of(2024, 12, 31));
  }

  @Test
  void leapDayOpenYearCountsDaysNotCalendarDate() {
    PeriodicReportWindow.Resolved window = PeriodicReportWindow.resolve("year", 2024, null, LocalDate.of(2024, 2, 29),
        null);

    assertThat(window.periodEnd()).isEqualTo(LocalDate.of(2024, 2, 29));
    assertThat(window.comparisonStart()).isEqualTo(LocalDate.of(2023, 1, 1));
    assertThat(window.comparisonEnd()).isEqualTo(LocalDate.of(2023, 3, 1));
  }

  @Test
  void futurePeriodIsRejected() {
    assertThatThrownBy(() -> PeriodicReportWindow.resolve("quarter", 2027, 1, TODAY, null))
        .isInstanceOf(BusinessRuleException.class)
        .hasMessageContaining("futur");
  }

  @Test
  void invalidGranularityAndQuarterAreRejected() {
    assertThatThrownBy(() -> PeriodicReportWindow.resolve("week", 2026, null, TODAY, null))
        .isInstanceOf(BusinessRuleException.class);
    assertThatThrownBy(() -> PeriodicReportWindow.resolve("quarter", 2026, null, TODAY, null))
        .isInstanceOf(BusinessRuleException.class)
        .hasMessageContaining("trimestre");
    assertThatThrownBy(() -> PeriodicReportWindow.resolve("quarter", 2026, 5, TODAY, null))
        .isInstanceOf(BusinessRuleException.class);
  }

  @Test
  void retentionFloorClampsCurrentAndComparison() {
    LocalDate floor = LocalDate.of(2024, 6, 1);
    PeriodicReportWindow.Resolved window = PeriodicReportWindow.resolve("year", 2025, null, TODAY, floor);

    assertThat(window.retentionClamped()).isTrue();
    assertThat(window.periodStart()).isEqualTo(LocalDate.of(2025, 1, 1));
    assertThat(window.periodEnd()).isEqualTo(LocalDate.of(2025, 12, 31));
    assertThat(window.comparisonStart()).isEqualTo(floor);
    assertThat(window.comparisonEnd()).isEqualTo(LocalDate.of(2024, 12, 31));
  }

  @Test
  void retentionInsideOpenYearMovesTheStart() {
    PeriodicReportWindow.Resolved window = PeriodicReportWindow.resolve("year", 2026, null, TODAY,
        LocalDate.of(2026, 6, 1));

    assertThat(window.retentionClamped()).isTrue();
    assertThat(window.periodStart()).isEqualTo(LocalDate.of(2026, 6, 1));
    assertThat(window.periodEnd()).isEqualTo(TODAY);
    assertThat(window.comparisonMode()).isEqualTo(ComparisonMode.SAME_ELAPSED);
  }

  @Test
  void closedMonthComparesToTheSameMonthLastYear() {
    PeriodicReportWindow.Resolved window = PeriodicReportWindow.resolve("month", 2025, null, 3, TODAY, null);

    assertThat(window.granularity()).isEqualTo(Granularity.MONTH);
    assertThat(window.month()).isEqualTo(3);
    assertThat(window.label()).isEqualTo("Mars 2025");
    assertThat(window.periodStart()).isEqualTo(LocalDate.of(2025, 3, 1));
    assertThat(window.periodEnd()).isEqualTo(LocalDate.of(2025, 3, 31));
    assertThat(window.inProgress()).isFalse();
    assertThat(window.comparisonMode()).isEqualTo(ComparisonMode.FULL);
    assertThat(window.comparisonStart()).isEqualTo(LocalDate.of(2024, 3, 1));
    assertThat(window.comparisonEnd()).isEqualTo(LocalDate.of(2024, 3, 31));
  }

  @Test
  void openMonthUsesSameElapsedDays() {
    PeriodicReportWindow.Resolved window = PeriodicReportWindow.resolve("month", 2026, null, 12, TODAY, null);

    assertThat(window.label()).isEqualTo("Décembre 2026");
    assertThat(window.inProgress()).isTrue();
    assertThat(window.comparisonMode()).isEqualTo(ComparisonMode.SAME_ELAPSED);
    assertThat(window.periodStart()).isEqualTo(LocalDate.of(2026, 12, 1));
    assertThat(window.periodEnd()).isEqualTo(TODAY);
    assertThat(window.comparisonStart()).isEqualTo(LocalDate.of(2025, 12, 1));
    assertThat(window.comparisonEnd()).isEqualTo(LocalDate.of(2025, 12, 15));
  }

  @Test
  void invalidMonthIsRejected() {
    assertThatThrownBy(() -> PeriodicReportWindow.resolve("month", 2026, null, null, TODAY, null))
        .isInstanceOf(BusinessRuleException.class)
        .hasMessageContaining("mois");
    assertThatThrownBy(() -> PeriodicReportWindow.resolve("month", 2027, null, 1, TODAY, null))
        .isInstanceOf(BusinessRuleException.class)
        .hasMessageContaining("futur");
  }
}
