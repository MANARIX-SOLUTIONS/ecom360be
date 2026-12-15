package com.ecom360.analytics.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MonthlyReportSeriesTest {

  @Test
  void missingMonthIsZeroAndProfitIsRevenueMinusExpenses() {
    List<MonthlyReportSeries.MonthPoint> months = MonthlyReportSeries.months(
        LocalDate.of(2026, 10, 1),
        LocalDate.of(2026, 12, 31),
        Map.of(LocalDate.of(2026, 10, 3), 100L, LocalDate.of(2026, 12, 1), 40L),
        Map.of(LocalDate.of(2026, 10, 20), 30L),
        Map.of(LocalDate.of(2026, 10, 3), 2L, LocalDate.of(2026, 10, 4), 1L));

    assertThat(months).hasSize(3);
    assertThat(months.get(0).month()).isEqualTo("2026-10");
    assertThat(months.get(0).revenue()).isEqualTo(100);
    assertThat(months.get(0).expenses()).isEqualTo(30);
    assertThat(months.get(0).profit()).isEqualTo(70);
    assertThat(months.get(0).salesCount()).isEqualTo(3);
    assertThat(months.get(1).month()).isEqualTo("2026-11");
    assertThat(months.get(1).revenue()).isZero();
    assertThat(months.get(1).expenses()).isZero();
    assertThat(months.get(1).profit()).isZero();
    assertThat(months.get(1).salesCount()).isZero();
    assertThat(months.get(2).revenue()).isEqualTo(40);
    assertThat(months.get(2).profit()).isEqualTo(40);
  }

  @Test
  void daysOutsideTheCivilPeriodAreIgnored() {
    List<MonthlyReportSeries.MonthPoint> months = MonthlyReportSeries.months(
        LocalDate.of(2025, 1, 1),
        LocalDate.of(2025, 1, 31),
        Map.of(LocalDate.of(2024, 12, 31), 999L, LocalDate.of(2025, 1, 2), 10L),
        Map.of(),
        Map.of());

    assertThat(months).hasSize(1);
    assertThat(months.get(0).revenue()).isEqualTo(10);
  }

  @Test
  void yearRollupBuildsFourQuarters() {
    List<MonthlyReportSeries.MonthPoint> months = MonthlyReportSeries.months(
        LocalDate.of(2025, 1, 1),
        LocalDate.of(2025, 12, 31),
        Map.of(
            LocalDate.of(2025, 1, 10), 10L,
            LocalDate.of(2025, 2, 10), 20L,
            LocalDate.of(2025, 4, 10), 5L),
        Map.of(LocalDate.of(2025, 1, 11), 3L),
        Map.of(LocalDate.of(2025, 2, 10), 4L));

    List<MonthlyReportSeries.QuarterPoint> quarters = MonthlyReportSeries.quarters(months);

    assertThat(quarters).hasSize(4);
    assertThat(quarters.get(0).label()).isEqualTo("T1");
    assertThat(quarters.get(0).revenue()).isEqualTo(30);
    assertThat(quarters.get(0).expenses()).isEqualTo(3);
    assertThat(quarters.get(0).profit()).isEqualTo(27);
    assertThat(quarters.get(0).salesCount()).isEqualTo(4);
    assertThat(quarters.get(1).revenue()).isEqualTo(5);
    assertThat(quarters.get(1).profit()).isEqualTo(5);
    assertThat(quarters.get(2).revenue()).isZero();
    assertThat(quarters.get(3).revenue()).isZero();
  }

  @Test
  void paymentSharesAndPercentChange() {
    assertThat(ReportFigures.sharePercent(200, 150)).isEqualTo(75.0);
    assertThat(ReportFigures.sharePercent(200, 50)).isEqualTo(25.0);
    assertThat(ReportFigures.sharePercent(0, 10)).isEqualTo(0);
    assertThat(ReportFigures.sharePercent(3, 1)).isCloseTo(33.3, within(0.001));

    assertThat(ReportFigures.percentChange(200L, 100L)).isEqualTo(100.0);
    assertThat(ReportFigures.percentChange(100L, 200L)).isEqualTo(-50.0);
    assertThat(ReportFigures.percentChange(0L, 0L)).isNull();
    assertThat(ReportFigures.percentChange(5L, 0L)).isEqualTo(100.0);
    assertThat(ReportFigures.percentChange(0d, 0d)).isNull();
    assertThat(ReportFigures.averageBasket(200, 4)).isEqualTo(50.0);
    assertThat(ReportFigures.averageBasket(0, 0)).isEqualTo(0);
  }

  @Test
  void emptyDaysOfAMonthStayZero() {
    List<MonthlyReportSeries.DayPoint> days = MonthlyReportSeries.days(
        LocalDate.of(2026, 3, 1),
        LocalDate.of(2026, 3, 3),
        Map.of(LocalDate.of(2026, 3, 2), 80L),
        Map.of(LocalDate.of(2026, 3, 2), 20L),
        Map.of(LocalDate.of(2026, 3, 2), 1L));

    assertThat(days).hasSize(3);
    assertThat(days.get(0).date()).isEqualTo("2026-03-01");
    assertThat(days.get(0).revenue()).isZero();
    assertThat(days.get(0).profit()).isZero();
    assertThat(days.get(1).revenue()).isEqualTo(80);
    assertThat(days.get(1).expenses()).isEqualTo(20);
    assertThat(days.get(1).profit()).isEqualTo(60);
    assertThat(days.get(1).salesCount()).isEqualTo(1);
    assertThat(days.get(2).revenue()).isZero();
  }
}
