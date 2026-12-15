package com.ecom360.analytics.application;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Regroupe des montants journaliers en mois civils, puis en trimestres. */
public final class MonthlyReportSeries {

  public record MonthPoint(
      String month, long revenue, long expenses, long profit, long salesCount) {}

  public record DayPoint(String date, long revenue, long expenses, long profit, long salesCount) {}

  public record QuarterPoint(
      int quarter, String label, long revenue, long expenses, long profit, long salesCount) {}

  private MonthlyReportSeries() {}

  /**
   * Un point par mois de {@code nominalStart} à {@code nominalEnd} inclus. Les mois sans mouvement
   * restent à zéro. Les jours hors de cet intervalle sont ignorés.
   */
  public static List<MonthPoint> months(
      LocalDate nominalStart,
      LocalDate nominalEnd,
      Map<LocalDate, Long> revenueByDay,
      Map<LocalDate, Long> expensesByDay,
      Map<LocalDate, Long> salesCountByDay) {
    YearMonth start = YearMonth.from(nominalStart);
    YearMonth end = YearMonth.from(nominalEnd);
    Map<YearMonth, long[]> buckets = new LinkedHashMap<>();
    for (YearMonth month = start; !month.isAfter(end); month = month.plusMonths(1)) {
      buckets.put(month, new long[3]);
    }
    add(buckets, revenueByDay, 0);
    add(buckets, expensesByDay, 1);
    add(buckets, salesCountByDay, 2);

    List<MonthPoint> points = new ArrayList<>(buckets.size());
    for (Map.Entry<YearMonth, long[]> entry : buckets.entrySet()) {
      long[] totals = entry.getValue();
      points.add(
          new MonthPoint(
              entry.getKey().toString(), totals[0], totals[1], totals[0] - totals[1], totals[2]));
    }
    return points;
  }

  /**
   * Un point par jour civil de {@code nominalStart} à {@code nominalEnd}. Les jours vides sont à 0.
   */
  public static List<DayPoint> days(
      LocalDate nominalStart,
      LocalDate nominalEnd,
      Map<LocalDate, Long> revenueByDay,
      Map<LocalDate, Long> expensesByDay,
      Map<LocalDate, Long> salesCountByDay) {
    List<DayPoint> points = new ArrayList<>();
    for (LocalDate day = nominalStart; !day.isAfter(nominalEnd); day = day.plusDays(1)) {
      long revenue = amount(revenueByDay, day);
      long expenses = amount(expensesByDay, day);
      long salesCount = amount(salesCountByDay, day);
      points.add(new DayPoint(day.toString(), revenue, expenses, revenue - expenses, salesCount));
    }
    return points;
  }

  private static long amount(Map<LocalDate, Long> days, LocalDate day) {
    if (days == null) {
      return 0L;
    }
    Long value = days.get(day);
    return value == null ? 0L : value;
  }

  /** Quatre trimestres T1–T4 dérivés des mois {@code yyyy-MM}. Les mois absents comptent pour 0. */
  public static List<QuarterPoint> quarters(List<MonthPoint> months) {
    long[][] totals = new long[4][3];
    if (months != null) {
      for (MonthPoint point : months) {
        int month = Integer.parseInt(point.month().substring(5, 7));
        int index = (month - 1) / 3;
        totals[index][0] += point.revenue();
        totals[index][1] += point.expenses();
        totals[index][2] += point.salesCount();
      }
    }
    List<QuarterPoint> points = new ArrayList<>(4);
    for (int quarter = 1; quarter <= 4; quarter++) {
      long[] row = totals[quarter - 1];
      points.add(new QuarterPoint(quarter, "T" + quarter, row[0], row[1], row[0] - row[1], row[2]));
    }
    return points;
  }

  private static void add(Map<YearMonth, long[]> buckets, Map<LocalDate, Long> days, int slot) {
    if (days == null || days.isEmpty()) {
      return;
    }
    for (Map.Entry<LocalDate, Long> entry : days.entrySet()) {
      if (entry.getKey() == null || entry.getValue() == null) {
        continue;
      }
      long[] bucket = buckets.get(YearMonth.from(entry.getKey()));
      if (bucket != null) {
        bucket[slot] += entry.getValue();
      }
    }
  }
}
