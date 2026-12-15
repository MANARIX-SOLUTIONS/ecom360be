package com.ecom360.analytics.application;

import com.ecom360.shared.domain.exception.BusinessRuleException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * Bornes civiles d'un rapport trimestriel ou annuel, et fenêtre de comparaison.
 *
 * <p>Une période close se compare au trimestre ou à l'année civile précédente en entier. Une
 * période encore en cours se compare au même nombre de jours depuis le début de cette période
 * précédente, pour ne pas opposer un trimestre partiel à un trimestre complet.
 */
public final class PeriodicReportWindow {

  public enum Granularity {
    QUARTER,
    YEAR,
    MONTH
  }

  public enum ComparisonMode {
    FULL,
    SAME_ELAPSED
  }

  public record Resolved(
      Granularity granularity,
      int year,
      Integer quarter,
      Integer month,
      String label,
      LocalDate nominalStart,
      LocalDate nominalEnd,
      LocalDate periodStart,
      LocalDate periodEnd,
      boolean inProgress,
      ComparisonMode comparisonMode,
      LocalDate comparisonStart,
      LocalDate comparisonEnd,
      boolean retentionClamped) {}

  private static final String[] MONTH_LABELS = {
    "Janvier",
    "Février",
    "Mars",
    "Avril",
    "Mai",
    "Juin",
    "Juillet",
    "Août",
    "Septembre",
    "Octobre",
    "Novembre",
    "Décembre"
  };

  private PeriodicReportWindow() {}

  /**
   * @param retentionFloor première date encore conservée, ou {@code null} si le plan ne tronque pas
   *     l'historique
   */
  public static Resolved resolve(
      String granularityRaw, int year, Integer quarter, LocalDate today, LocalDate retentionFloor) {
    return resolve(granularityRaw, year, quarter, null, today, retentionFloor);
  }

  /**
   * @param month mois civil 1–12, obligatoire si {@code granularity} vaut {@code month}
   * @param retentionFloor première date encore conservée, ou {@code null} si le plan ne tronque pas
   *     l'historique
   */
  public static Resolved resolve(
      String granularityRaw,
      int year,
      Integer quarter,
      Integer month,
      LocalDate today,
      LocalDate retentionFloor) {
    if (today == null) {
      throw new IllegalArgumentException("today is required");
    }
    Granularity granularity = parseGranularity(granularityRaw);
    if (year < 1 || year > 9999) {
      throw new BusinessRuleException("Année invalide.");
    }

    Integer quarterValue = null;
    Integer monthValue = null;
    LocalDate nominalStart;
    LocalDate nominalEnd;
    String label;
    if (granularity == Granularity.QUARTER) {
      if (quarter == null || quarter < 1 || quarter > 4) {
        throw new BusinessRuleException("Le trimestre doit être compris entre 1 et 4.");
      }
      quarterValue = quarter;
      LocalDate[] bounds = quarterBounds(year, quarter);
      nominalStart = bounds[0];
      nominalEnd = bounds[1];
      label = "T" + quarter + " " + year;
    } else if (granularity == Granularity.MONTH) {
      if (month == null || month < 1 || month > 12) {
        throw new BusinessRuleException("Le mois doit être compris entre 1 et 12.");
      }
      monthValue = month;
      nominalStart = LocalDate.of(year, month, 1);
      nominalEnd = nominalStart.plusMonths(1).minusDays(1);
      label = MONTH_LABELS[month - 1] + " " + year;
    } else {
      nominalStart = LocalDate.of(year, 1, 1);
      nominalEnd = LocalDate.of(year, 12, 31);
      label = Integer.toString(year);
    }

    if (nominalStart.isAfter(today)) {
      throw new BusinessRuleException("La période demandée est entièrement dans le futur.");
    }

    boolean inProgress = nominalEnd.isAfter(today);
    LocalDate periodEnd = inProgress ? today : nominalEnd;
    ComparisonMode mode = inProgress ? ComparisonMode.SAME_ELAPSED : ComparisonMode.FULL;

    LocalDate[] previous = previousNominal(granularity, year, quarterValue, monthValue);
    LocalDate comparisonStart = previous[0];
    LocalDate comparisonEnd = previous[1];
    if (mode == ComparisonMode.SAME_ELAPSED) {
      long elapsedDays = ChronoUnit.DAYS.between(nominalStart, periodEnd) + 1;
      comparisonEnd = comparisonStart.plusDays(elapsedDays - 1);
      if (comparisonEnd.isAfter(previous[1])) {
        comparisonEnd = previous[1];
      }
    }

    LocalDate periodStart = nominalStart;
    boolean retentionClamped = false;
    if (retentionFloor != null) {
      if (periodStart.isBefore(retentionFloor)) {
        periodStart = retentionFloor;
        retentionClamped = true;
      }
      if (comparisonStart.isBefore(retentionFloor)) {
        comparisonStart = retentionFloor;
        retentionClamped = true;
      }
    }
    if (periodEnd.isBefore(periodStart)) {
      periodEnd = periodStart;
    }
    if (comparisonEnd.isBefore(comparisonStart)) {
      comparisonEnd = comparisonStart;
    }

    return new Resolved(
        granularity,
        year,
        quarterValue,
        monthValue,
        label,
        nominalStart,
        nominalEnd,
        periodStart,
        periodEnd,
        inProgress,
        mode,
        comparisonStart,
        comparisonEnd,
        retentionClamped);
  }

  private static Granularity parseGranularity(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new BusinessRuleException("Granularité invalide : quarter, year ou month.");
    }
    return switch (raw.trim().toLowerCase(Locale.ROOT)) {
      case "quarter" -> Granularity.QUARTER;
      case "year" -> Granularity.YEAR;
      case "month" -> Granularity.MONTH;
      default -> throw new BusinessRuleException("Granularité invalide : quarter, year ou month.");
    };
  }

  private static LocalDate[] previousNominal(
      Granularity granularity, int year, Integer quarter, Integer month) {
    if (granularity == Granularity.YEAR) {
      int previousYear = year - 1;
      return new LocalDate[] {LocalDate.of(previousYear, 1, 1), LocalDate.of(previousYear, 12, 31)};
    }
    if (granularity == Granularity.MONTH) {
      LocalDate start = LocalDate.of(year, month, 1).minusYears(1);
      return new LocalDate[] {start, start.plusMonths(1).minusDays(1)};
    }
    int previousQuarter = quarter == 1 ? 4 : quarter - 1;
    int previousYear = quarter == 1 ? year - 1 : year;
    return quarterBounds(previousYear, previousQuarter);
  }

  private static LocalDate[] quarterBounds(int year, int quarter) {
    int startMonth = (quarter - 1) * 3 + 1;
    LocalDate start = LocalDate.of(year, startMonth, 1);
    LocalDate end = start.plusMonths(3).minusDays(1);
    return new LocalDate[] {start, end};
  }
}
