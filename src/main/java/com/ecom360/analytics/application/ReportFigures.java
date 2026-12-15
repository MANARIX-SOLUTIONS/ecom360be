package com.ecom360.analytics.application;

/** Parts et variations affichées dans un rapport d'activité. */
public final class ReportFigures {

  private ReportFigures() {}

  /** Part en % arrondie au dixième. 0 si le total est nul. */
  public static double sharePercent(long total, long part) {
    return total > 0 ? Math.round(1000.0 * part / total) / 10.0 : 0;
  }

  /**
   * Variation en % arrondie au centième. {@code null} si les deux valeurs sont nulles. 100 si la
   * référence est nulle et la valeur courante ne l'est pas.
   */
  public static Double percentChange(long current, long previous) {
    if (previous == 0) {
      return current == 0 ? null : 100.0;
    }
    return Math.round(((current - previous) / (double) previous) * 10000.0) / 100.0;
  }

  public static Double percentChange(double current, double previous) {
    if (previous == 0d) {
      return current == 0d ? null : 100.0;
    }
    return Math.round(((current - previous) / previous) * 10000.0) / 100.0;
  }

  public static double averageBasket(long revenue, long salesCount) {
    if (salesCount <= 0) {
      return 0;
    }
    return Math.round((revenue * 100.0) / salesCount) / 100.0;
  }
}
