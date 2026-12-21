# Periodic activity reports

`GET /api/v1/reports/activity` returns a presentable activity summary for one civil month, quarter, or year. The payload includes KPIs, a comparison against a previous window, a monthly series, and — for a month — a day-by-day series. Payments, expenses by category, top products, and optional gross margin are included for the current window only.

This endpoint is separate from the dashboard (`/api/v1/dashboard`) and the global store view (`/api/v1/dashboard/global`). Those APIs accept free date ranges. This one always uses civil month, quarter, or year bounds.

Amounts are integer currency units (`business.currency`, default `XOF`). `profit` is completed-sale revenue minus expenses. It is not a bank balance. Gross margin, when present, uses each product's **current** `costPrice`.

## Request

```http
GET /api/v1/reports/activity?granularity=quarter&year=2025&quarter=2
Authorization: Bearer <access token>
```

| Parameter | Required | Meaning |
| --- | --- | --- |
| `granularity` | yes | `month`, `quarter`, or `year` (trimmed, case-insensitive) |
| `year` | yes | Civil year, 1–9999 |
| `quarter` | for `quarter` | 1–4. Ignored for `month` and `year` |
| `month` | for `month` | 1–12. Ignored for `quarter` and `year` |
| `storeId` | no | Limit the report to one store |

Examples:

```http
GET /api/v1/reports/activity?granularity=year&year=2025
GET /api/v1/reports/activity?granularity=month&year=2025&month=3&storeId=<uuid>
GET /api/v1/reports/activity?granularity=QUARTER&year=2026&quarter=4
```

A missing `granularity` or `year` is rejected by Spring MVC before the report service runs. Invalid granularity, quarter, month, year, or a period whose first day is after today becomes HTTP 422 ProblemDetail (`BusinessRuleException`).

## Who can call it

The route requires a JWT. After that, `PeriodicReportService.activity` applies these checks in order:

1. The token must carry a `businessId`. A platform admin token with a null `businessId` is rejected with HTTP 403 `Business context required`. This is stricter than the dashboard, which allows a platform admin with no business.
2. The role must have `REPORTS_READ`. Platform admins pass this check. Default system roles `PROPRIETAIRE`, `GESTIONNAIRE`, and `CAISSIER` all receive `REPORTS_READ` (migration `V59` and `BusinessRoleBootstrapService`). Navigation key `reports` uses the same permission.
3. The current plan must have `feature_reports`. Otherwise HTTP 403: `Rapports et analyses non inclus dans le plan Starter. Passez au plan Pro.`
4. The current plan must have `feature_advanced_reports`. Otherwise HTTP 403: `Rapports trimestriels et annuels non inclus dans votre plan. Passez au plan Business.` Monthly reports use this same gate. The message does not mention months.

Seeded plans after `V32` / `V33`:

| Plan | `feature_reports` | `feature_advanced_reports` | History kept |
| --- | --- | --- | --- |
| `starter` | false | false | 3 months |
| `pro` (also the 14-day trial) | true | false | 12 months |
| `business` | true | true | unlimited (`0`) |

A trial therefore cannot open this report. The dashboard still works on Pro, with a free date range.

If `getPlanForBusiness` finds no access-granting subscription, both feature checks are skipped and history is not clamped. In that case `kpis.grossMargin` stays null because margin visibility reads `feature_advanced_reports` and treats a missing plan as false. `SubscriptionRequiredFilter` normally returns HTTP 402 `SUBSCRIPTION_REQUIRED` before this path when the business has no `trialing` or `active` subscription whose `currentPeriodEnd` is today or later.

A suspended business is stopped earlier by `BusinessSuspendedFilter` (HTTP 403, code `BUSINESS_SUSPENDED`).

## Period window

`PeriodicReportWindow` uses `LocalDate.now(ZoneId.systemDefault())` as today.

| Granularity | Label | Nominal bounds |
| --- | --- | --- |
| `quarter` | `T2 2025` | First through last day of that quarter |
| `month` | `Mars 2025` | First through last day of that month |
| `year` | `2025` | 1 January through 31 December |

A period is **closed** when its last civil day is today or earlier. `periodEnd` is then that last day, `inProgress` is false, and `comparisonMode` is `FULL`.

A period is **in progress** when its last civil day is after today. `periodEnd` is today, `inProgress` is true, and `comparisonMode` is `SAME_ELAPSED`. The last day of a quarter or month counts as closed: on 31 March 2026, Q1 2026 is closed.

### Comparison window

| Current period | Closed (`FULL`) | In progress (`SAME_ELAPSED`) |
| --- | --- | --- |
| Quarter | Previous full quarter (Q1 compares to Q4 of the previous year) | Same number of elapsed days from the start of the previous quarter, capped at that quarter's last day |
| Year | Previous full civil year | Same number of elapsed days from 1 January of the previous year |
| Month | Same month of the previous year | Same number of elapsed days from the first of that month last year, capped at that month's last day |

Elapsed days are counted from the **nominal** start, inclusive. They are not calendar-date aligned.

Verified examples (`PeriodicReportWindowTest`, today = 15 December 2026 unless noted):

- Closed Q2 2025 compares to 1 January–31 March 2025.
- Open Q4 2026 on 15 December compares to 1 July–14 September 2026 (76 elapsed days).
- Open year 2026 on 15 December compares to 1 January–15 December 2025.
- Open year 2024 on 29 February compares to 1 January–1 March 2023, because 2024-01-01 through 2024-02-29 is 60 days and 2023 has no 29 February.
- Closed March 2025 compares to March 2024, not to February 2025.
- Open December 2026 on 15 December compares to 1–15 December 2025.

The dashboard comparison is different: it takes the current effective range and the immediately preceding range of the same length.

### Retention clamp

`data_retention_months` greater than 0 sets a floor of today minus that many months. The floor is applied **after** the comparison window is built:

- If `periodStart` is before the floor, `periodStart` moves to the floor.
- If `comparisonStart` is before the floor, `comparisonStart` moves to the floor.
- If an end date is then before its start, that end is set equal to the start.
- `retentionClamped` is true when either start moved.

`periodEnd` is not rewritten to hide days after today. On the seeded Business plan, retention is unlimited (`data_retention_months = 0`), so this clamp does not run.

The clamp still runs for any plan that both passes the advanced-reports gate and has `data_retention_months > 0`. A floor inside the current period moves `periodStart`. A floor after `comparisonEnd` collapses the comparison window onto the floor date. Seeded Pro has a 12-month retention and `feature_advanced_reports = false`, so it never reaches this clamp on this endpoint.

## What is counted

Sales queries use `sale.status = 'completed'` and a half-open instant window `[periodStart 00:00, periodEnd+1 00:00)` in the JVM default zone. Voided sales are excluded. Sale totals are `sale.total` (TTC).

Expenses use inclusive `expenseDate BETWEEN start AND end`. A business-wide query includes expenses with a null `storeId`. A store-scoped query (`storeId` set, or a restricted user whose figures are loaded store by store) excludes those unassigned expenses.

Daily sale buckets use the database `DATE(created_at)` grouping. The repository comment notes that this matches the instant window when the JVM and the database session share a zone.

`revenueBasis` is always `COMPLETED_SALES_TTC`. `profitBasis` is always `REVENUE_MINUS_EXPENSES`.

## Store scope

`storeRepo.findByBusinessId` loads every store of the business, including inactive ones.

Assignment comes from `business_user_store` for the caller's membership. An empty assignment list means unrestricted.

| Caller | `storeId` omitted | `storeId` given |
| --- | --- | --- |
| Unrestricted | All business stores. `storeId` and `storeName` are null. Business-wide sale and expense queries. | That store, if it belongs to the business |
| Restricted | Only assigned stores. If exactly one store is assigned, `storeId` and `storeName` are filled in | That store, if it is in the assignment list |

A store from another business, or a store outside a restricted assignment, returns HTTP 403 `Boutique hors périmètre`. The dashboard does not apply this assignment check.

`storeScope` lists the stores actually covered. When `storeId` is present on the request, `stores` is an empty list.

When `storeId` is omitted:

- Unrestricted callers get `stores` from grouped queries. A store with neither completed sales nor expenses in the window is omitted. Unassigned expenses appear as a row with `storeId` null and `storeName` `Communes`. Sort is revenue descending, then expenses descending.
- Restricted callers get one row per covered store, including zeros. Sort is revenue descending, then store name.

Share fields use `sharePercent`: `round(1000 * part / total) / 10`, or `0` when the total is 0.

## Response shape

Top-level fields: `granularity`, `label`, `currency`, `periodStart`, `periodEnd`, `inProgress`, `comparisonMode`, `comparisonStart`, `comparisonEnd`, `retentionClamped`, `storeId`, `storeName`, `storeScope`, `generatedAt`, `kpis`, `comparison`, `months`, `days`, `quarters`, `payments`, `expensesByCategory`, `topProducts`, `topMarginProducts`, `stores`, `revenueBasis`, `profitBasis`, `marginBasis`.

`granularity` in the response is lowercase (`month`, `quarter`, `year`). `comparisonMode` is the enum name (`FULL` or `SAME_ELAPSED`).

### KPIs and comparison

`kpis` and `comparison.kpis` contain `revenue`, `expenses`, `profit`, `salesCount`, `averageBasket`, and `grossMargin`.

- `averageBasket` is `round(revenue * 100 / salesCount) / 100`, or `0` when `salesCount` is 0.
- Each money delta is `{ absolute, percent }` where `absolute` is current minus previous.
- `percent` is `round(((current - previous) / previous) * 10000) / 100`. If both values are 0, `percent` is null. If the previous value is 0 and the current value is not, `percent` is `100.0`.
- `comparison.grossMargin` is null when either side's margin is null.

### Series

`months` always covers every civil month from `nominalStart` through `nominalEnd`, including months with no movement (zeros) and months after today in an in-progress period (also zeros, because figures are loaded only through `periodEnd`). Keys are `yyyy-MM`.

`quarters` is filled only for `granularity=year` (always four points, `T1`–`T4`). Otherwise it is empty.

`days` is filled only for `granularity=month` (every civil day of that month, including days after today). Otherwise it is empty.

Month and day `profit` is that bucket's revenue minus expenses.

### Breakdowns

- `payments`: completed-sale revenue by `paymentMethod`, amount descending. A null method is reported as `cash`.
- `expensesByCategory`: non-zero category totals, amount descending, then name. A missing category name becomes `Catégorie`.
- `topProducts`: at most 10 rows, revenue descending, then product name. Grouping is `(productId, productName)` from the sale line, so a renamed product can appear twice.
- `topMarginProducts`: at most 10 rows, margin descending. Empty when margin is unavailable.

### Gross margin

Margin is shown only when the current plan has `feature_advanced_reports`. Then `marginBasis` is `ESTIMATED_CURRENT_COST`. Otherwise `kpis.grossMargin` is null, `comparison.grossMargin` is null, `topMarginProducts` is empty, and `marginBasis` is `UNAVAILABLE`.

For each product group, margin is `line revenue − current costPrice × quantity`. A product missing from the catalog contributes cost `0`. Previous-period margin uses the same current costs, not the cost at the time of sale. Margin can be negative.

The unit test `grossMarginStaysEmptyWithoutAdvancedReports` stubs the plan flag to false and still calls the service. In production, `requireFeatureAdvancedReports` rejects that plan before the report is built. The remaining production path with a null margin is a missing plan row after the subscription filter has already allowed the request.

## Errors

| Condition | HTTP | Body |
| --- | --- | --- |
| No JWT | 401 | Authentication entry point |
| Suspended business | 403 | `{code: BUSINESS_SUSPENDED, message}` |
| No access-granting subscription | 402 | `{code: SUBSCRIPTION_REQUIRED, message}` |
| Missing business, missing `REPORTS_READ`, plan feature off, store out of scope | 403 | ProblemDetail, title `Forbidden` |
| Invalid granularity, year, quarter, month, or future period | 422 | ProblemDetail, title `Business Rule Violation` |

## Pitfalls

- Monthly reports need the Business advanced-reports flag. The 403 text still says quarterly and annual reports.
- Trial and Pro can open the dashboard and, on Pro, the global view. They cannot open this report.
- An in-progress period compares the same number of elapsed days, not the same calendar end date. Leap day is the usual surprise.
- Month comparison is year-over-year, not month-over-month. Quarter comparison is the previous quarter, not the same quarter last year.
- Series include future months or days of the nominal period as zeros. KPIs stop at today.
- Business-wide totals include unassigned expenses. A single-store report does not.
- Restricted users never see other stores, even when `storeId` is omitted. Unrestricted users see inactive stores in `storeScope`.
- Gross margin uses today's catalog cost. Changing `costPrice` changes historical margin on the next request.
- Dashboard figures for "this month" will not match this report when the dashboard range, comparison rule, or store assignment differs.
- There is no PDF or Excel export on this route. Plan flags `feature_export_pdf` and `feature_export_excel` are unused here.
- The report is computed on each request. It is not stored and not served from `CacheConfig`.

## Code map

| Piece | Path |
| --- | --- |
| HTTP API | `analytics/infrastructure/web/PeriodicReportController.java` |
| Window, comparison, retention | `analytics/application/PeriodicReportWindow.java` |
| Month, day, and quarter series | `analytics/application/MonthlyReportSeries.java` |
| Shares, percent change, basket | `analytics/application/ReportFigures.java` |
| Response record | `analytics/application/dto/PeriodicReportResponse.java` |
| Assembly, scope, margin | `analytics/application/service/PeriodicReportService.java` |
| Plan gates and retention | `tenant/application/service/SubscriptionService.java` |
| Completed-sale aggregates | `sales/domain/repository/SaleRepository.java`, `SaleLineRepository.java` |
| Expense aggregates | `expense/domain/repository/ExpenseRepository.java` |
| Permission seed | `db/migration/V59__reports_read_permission.sql` |
| Tests | `PeriodicReportWindowTest`, `MonthlyReportSeriesTest`, `PeriodicReportServiceTest` |
