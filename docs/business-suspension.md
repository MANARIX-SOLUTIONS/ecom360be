# Business suspension

Platform admins can set `business.status` to `suspended`. Merchant logins, token refresh, and authenticated API calls for that business are then rejected. The subscription row is left as it is, and existing JWTs are not revoked. Each later request checks the business row again.

Suspension is not subscription expiry. `expired`, `trial`, and `active` pass this check. A business whose subscription no longer grants access is handled afterward by `SubscriptionRequiredFilter` (HTTP 402, code `SUBSCRIPTION_REQUIRED`).

## Status values

`business.status` is a `varchar(20)` with no check constraint (default `active`). `Business.isSuspended()` is true only for the exact string `suspended`.

| Value | Who writes it | Effect on this gate |
| --- | --- | --- |
| `trial` | `Business.create`, trial creation | Allowed through |
| `active` | Column default, `Business.activate()` | Allowed through |
| `expired` | Expiration job and lazy expire, and only when the current value is `trial` or `active` | Allowed through this gate |
| `suspended` | `Business.suspend()` | Blocked |

The expiration job and lazy expire never replace `suspended`. A suspended tenant stays suspended after the subscription period ends.

## Turn suspension on and off

All three calls require a platform-admin access token (`/api/v1/admin/**` requires `ROLE_PLATFORM_ADMIN`).

### Suspend or reactivate only the business row

```http
PATCH /api/v1/admin/businesses/{id}/status
Content-Type: application/json

{"status":"suspended"}
```

`status` is required and trimmed. The only accepted values are `suspended` and `active` (case-sensitive). Anything else, including `expired` or `trial`, returns HTTP 400 with a ProblemDetail whose detail is `Invalid status: …`. Success is HTTP 204.

`AdminBusinessService.setStatus` loads the business, calls `suspend()` or `activate()`, and saves. It does not cancel or create a subscription, does not write an audit log, and does not read the `UserPrincipal` argument.

### Reactivate as a side effect of billing changes

These admin calls also call `Business.activate()`, clear `trialEndsAt`, and set `trialUsedAt` to now:

- `PATCH /api/v1/admin/businesses/{id}/plan`
- `POST /api/v1/admin/businesses/{id}/subscription/renew`

Use the status endpoint when the subscription should stay unchanged. Use plan assign or renew when the tenant should become `active` and receive a new `active` subscription.

After a plain reactivate (`{"status":"active"}`), the suspension filter allows the next request. `SubscriptionRequiredFilter` still returns 402 when no `trialing` or `active` subscription has `currentPeriodEnd` on or after today.

## Login and refresh

`POST /api/v1/auth/login` and `POST /api/v1/auth/refresh` are public. The JWT filter does not authenticate them (`refresh` tokens are ignored; login has no access token), so `BusinessSuspendedFilter` does not run. `AuthService` enforces suspension and throws `BusinessRuleException`.

That exception becomes HTTP 422 ProblemDetail:

```json
{
  "type": "about:blank",
  "title": "Business Rule Violation",
  "status": 422,
  "detail": "Cette entreprise est suspendue. Contactez le support.",
  "timestamp": "2026-12-14T20:00:00Z"
}
```

There is no `code` field. `timestamp` is added by `GlobalExceptionHandler`.

Login order for a known email:

1. `users.is_active` must be true, otherwise `Account is deactivated`.
2. The password hash is not compared. The `passwordEncoder.matches` check in `AuthService.login` is commented out, so this 422 does not mean the password was correct.
3. The first accepted and active `business_user` row is selected (`acceptedAt` not null and `isActive` true). `findByUserId` has no `ORDER BY`. If that list is empty, the error is `No active business membership found`.
4. When `users.is_platform_admin` is not true, the business row is loaded. A missing row is treated as suspended (`orElse(true)`). Status `suspended` throws the French message above.
5. Only a passing check updates `last_login_at`, writes a `LOGIN` audit event, and returns tokens.

Refresh uses the same membership pick. It does not read `businessId` from the refresh token. The suspension check runs when that membership has a business id and the user is not a platform admin. A user with no accepted active membership still receives tokens with a null `businessId`.

Platform admins (`users.is_platform_admin`) skip the check on both login and refresh, including when the selected membership's business is suspended. Their access token is issued with `platformAdmin: true` and `role: PLATFORM_ADMIN`.

## Authenticated requests

`SecurityConfig` orders the filters as JWT authentication, then `BusinessSuspendedFilter`, then `SubscriptionRequiredFilter`.

The suspension filter allows the request when any of these is true:

- There is no authentication yet.
- The principal is not a `UserPrincipal`, or `businessId` is null.
- `UserPrincipal.isPlatformAdmin()` is true (`platformAdmin` claim, or `role` equal to `PLATFORM_ADMIN` ignoring case).
- The request URI starts with `/api/v1/admin`.

Otherwise it loads `business` by the token's `businessId`. A missing row counts as suspended. A suspended business gets HTTP 403 and the filter does not call the rest of the chain:

```json
{
  "code": "BUSINESS_SUSPENDED",
  "message": "Cette entreprise est suspendue. Contactez le support."
}
```

This body is a flat JSON object, not ProblemDetail. Because the chain stops, a suspended business with an expired subscription still gets 403 rather than 402.

The `/api/v1/admin` prefix skip does not open admin routes to merchants. Authorization still requires `ROLE_PLATFORM_ADMIN` for `/api/v1/admin/**`. There is no session store consulted on this path (`SessionRepository` is unused). An access token issued before suspension fails on the next merchant call and is not deleted.

`/api/v1/subscription` is not exempt. A suspended merchant cannot list plans or change plan with their own token. Reactivation is an admin action.

## Calls that still succeed

These do not consult `business.status`:

| Call | Why it is unaffected |
| --- | --- |
| `POST /api/v1/auth/forgot-password` | No suspension check in `AuthService` |
| `POST /api/v1/auth/reset-password` | Same |
| `POST /api/v1/auth/demo-request` | Same |
| `GET /api/v1/public/product-images/**` | Public, unless the client also sends a merchant access token |
| `GET /api/v1/public/business-logos/**` | Same |
| `POST /api/v1/public/commerce/webhooks/**` | HMAC webhook. Ingestion does not read `business.status`. Plan sales quota and other sale rules still apply |
| Actuator health and info | Public when no merchant access token is sent |

`JwtAuthenticationFilter` still authenticates a valid access token on public URLs. `BusinessSuspendedFilter` then returns 403 for a suspended merchant, including on `/api/v1/public/**` and `/actuator/health`. Call those URLs without an `Authorization` header.

`POST /api/v1/auth/change-password` is authenticated and is not under `/api/v1/admin`, so a suspended merchant receives the 403 filter body and the service method does not run.

## Operational pitfalls

- Login/refresh report suspension as 422 ProblemDetail. Every other authenticated merchant call reports it as 403 with `code` `BUSINESS_SUSPENDED`. Same French message, different shape.
- A missing `business` row fails closed in both places. Login and refresh return 422. In-request checks return 403.
- Only the first accepted active membership is considered. Another membership of the same user is not checked, and the token's `businessId` is the one the filter will use later.
- Suspending does not end the subscription. Reactivating with the status endpoint does not create one. Plan assign and renew do both: they set `active` and insert a new subscription.
- `trial` and `active` are the only statuses the expiration job will move to `expired`. Suspend first if the tenant must stay blocked after the period ends.
- The login bypass reads the database flag `users.is_platform_admin`. The request filter reads the access token. A token issued before the flag was turned on is still blocked until the admin logs in again.

## Code map

| Piece | Path |
| --- | --- |
| Status helpers and message | `tenant/domain/model/Business.java` |
| Admin status, plan assign, renew | `admin/infrastructure/web/AdminBusinessController.java`, `admin/application/service/AdminBusinessService.java` |
| Login and refresh check | `identity/application/service/AuthService.java` |
| Email lookup (no status filter) | `identity/domain/repository/UserRepository.java` (`findByEmail`) |
| Request filter and chain order | `tenant/infrastructure/security/BusinessSuspendedFilter.java`, `identity/infrastructure/security/SecurityConfig.java` |
| 422 vs 400 mapping | `shared/infrastructure/web/GlobalExceptionHandler.java` |
| Later 402 gate | `tenant/infrastructure/security/SubscriptionRequiredFilter.java` |
