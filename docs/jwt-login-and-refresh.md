# JWT login, refresh, and request authentication

The API is stateless. Login and refresh return a signed access token and a signed refresh token. Later requests send the access token as `Authorization: Bearer <token>`. The server does not keep a session row for these tokens.

There is no public `POST /api/v1/auth/register` route. New tenants are created when a platform admin approves a demo request.

## Intent

- Issue a short-lived access token that carries the user, tenant, and role used by later requests.
- Issue a longer-lived refresh token that can mint a new pair without sending the password again.
- Keep authentication independent of the unused `session` table.

## Public auth routes

`SecurityConfig` permits these paths without a JWT:

| Method | Path | Success |
| --- | --- | --- |
| `POST` | `/api/v1/auth/login` | 200 `AuthResponse` |
| `POST` | `/api/v1/auth/refresh` | 200 `AuthResponse` |
| `POST` | `/api/v1/auth/demo-request` | 202 acknowledgement |
| `POST` | `/api/v1/auth/forgot-password` | 204 |
| `POST` | `/api/v1/auth/reset-password` | 204 |

`POST /api/v1/auth/change-password` requires a JWT. There is no logout route. Clients drop the tokens they hold.

## Login

```http
POST /api/v1/auth/login
Content-Type: application/json

{
  "email": "minabio@demo.local",
  "password": "password123"
}
```

`LoginRequest` requires a non-blank `@Email` and a non-blank password. `AuthService.login` loads `UserRepository.findByEmail` with the submitted string as-is. The lookup is case-sensitive and does not trim. Demo-request submission is the path that lowercases email first.

Login then:

1. Rejects an unknown email with HTTP 422 `Invalid email or password`.
2. Rejects `users.is_active = false` with HTTP 422 `Account is deactivated`.
3. Leaves the password-hash comparison commented out in `AuthService.login`. Any non-blank password is accepted for an active user that also has a membership.
4. Loads `business_user` rows for that user and takes the first row that is accepted (`accepted_at` is set) and `is_active`. `findByUserId` has no `ORDER BY`, so a user with two memberships does not get a stable tenant choice.
5. Rejects a missing membership with HTTP 422 `No active business membership found`. Platform admins still need that membership.
6. For a non-admin, rejects a suspended business, or a missing business row, with HTTP 422 and `Cette entreprise est suspendue. Contactez le support.`
7. Sets `last_login_at`, writes a `LOGIN` audit event, and returns `AuthResponse`.

`BusinessUser.create` sets `acceptedAt` immediately, so an invited member can log in before opening the set-password link.

## Refresh

```http
POST /api/v1/auth/refresh
Content-Type: application/json

{
  "refreshToken": "<refresh token>"
}
```

`AuthService.refreshToken` parses the token, requires claim `type` = `refresh`, reloads the user, and rebuilds the tenant claims from the database.

Differences from login:

- An expired or badly signed refresh token throws `JwtAuthenticationException`. That call goes through `GlobalExceptionHandler` and returns HTTP 401 ProblemDetail (`title` `Unauthorized`, `detail` `Token expired` or `Invalid token`).
- An access token posted as `refreshToken` parses, then fails the type check with HTTP 422 `Invalid refresh token`.
- A missing membership does **not** fail refresh. The new access token then has null `businessId`, `role`, and `roleId`.
- Refresh does not write a `LOGIN` audit event and does not update `last_login_at`.
- Refresh still rejects an inactive user, and still rejects a suspended business for a non-admin.

Refresh always returns a new access token **and** a new refresh token. Older refresh tokens stay valid until they expire. Nothing stores or revokes them.

## Token response

`AuthResponse` fields:

| Field | Meaning |
| --- | --- |
| `accessToken` | JWT used on later requests |
| `refreshToken` | JWT used only on `/auth/refresh` |
| `expiresIn` | Access-token lifetime in **seconds** (`jwt.expiration-ms / 1000`) |
| `userId`, `email`, `fullName` | Current user row |
| `businessId` | Membership chosen at login or refresh |
| `role` | Tenant role code, or `PLATFORM_ADMIN` |
| `planSlug` | Current granting plan slug, or null |

`planSlug` comes from `SubscriptionService.getPlanSlugForBusiness`. That lookup keeps the newest `trialing` or `active` subscription and lazy-expires it when `currentPeriodEnd` is before today. A successful login can therefore return `planSlug: null` after the period ends. Tenant routes then fail the subscription filter with HTTP 402.

Jackson is configured by `JacksonConfig`, which does not apply `default-property-inclusion: non_null`. A null `planSlug` or `businessId` is present in the JSON.

## Token claims

Access token (`JwtService.generateAccessToken`):

| Claim | Value |
| --- | --- |
| `sub` | User UUID |
| `email` | User email at issue time |
| `businessId` | Membership business UUID, or null |
| `role` | `PLATFORM_ADMIN` for a platform admin, otherwise the business role code |
| `roleId` | Business role UUID. Null for a platform admin |
| `platformAdmin` | `users.is_platform_admin` |
| `type` | `access` |
| `exp` | Now plus `jwt.expiration-ms` |

Refresh token (`generateRefreshToken`) contains only `sub`, `type` = `refresh`, `iat`, and `exp`. Tenant and role are resolved again on refresh.

HMAC uses `jwt.secret`. Startup fails when that secret is shorter than 32 bytes: `JWT secret must be at least 256 bits (32 characters)`. The `prod` profile has no default for `JWT_SECRET`.

| Profile | Access lifetime | Refresh lifetime |
| --- | --- | --- |
| Base / default `dev` | 24 hours (`86400000`) | 7 days (`604800000`) |
| `prod` | 1 hour | 24 hours |
| `test` | 1 minute | 2 minutes |

Environment variables `JWT_EXPIRATION_MS` and `JWT_REFRESH_EXPIRATION_MS` override the base YAML. The `prod` profile hardcodes the 1 hour / 24 hour values.

## How a later request is authenticated

`SecurityConfig` is stateless (`SessionCreationPolicy.STATELESS`). CSRF is off.

1. `JwtAuthenticationFilter` reads `Authorization`. A missing header, or a value that does not start with `Bearer `, leaves the request anonymous.
2. `parseToken` verifies the signature. Expiry becomes `Token expired`. A bad signature or malformed token becomes `Invalid token`.
3. The filter swallows `JwtAuthenticationException` and continues. It does not log the failure. A protected route then hits `JwtAuthenticationEntryPoint`, which returns HTTP 401:

```json
{
  "error": "Unauthorized",
  "message": "Full authentication is required to access this resource",
  "path": "/api/v1/stores"
}
```

The entry-point `message` is the framework text for an anonymous request. The swallowed `Token expired` / `Invalid token` reason is not copied into that body.

4. A token whose `type` is not `access` is ignored the same way. Sending a refresh token as the Bearer credential does not authenticate the call.
5. On success the filter builds `UserPrincipal` from the claims. It adds `ROLE_<role>` and, when `platformAdmin` is true, `ROLE_PLATFORM_ADMIN`. When both `roleId` and `businessId` are present, it also adds each permission code from `CachedRolePermissions`.
6. `BusinessSuspendedFilter` then `SubscriptionRequiredFilter` run. Login and refresh never reach those filters, because they are public and unauthenticated at filter time.

Permission checks in services use `UserPrincipal.roleId()` and `CachedRolePermissions`, not the authority strings. A platform admin passes `RolePermissionService.can` even though the access token has a null `roleId`.

The access token is a snapshot. Changing the user's email, role, or membership does not rewrite tokens already issued. The next login or refresh reloads those values from the database. Password change and password reset also leave existing tokens valid until they expire.

## Local seed accounts

Flyway seeds these users on a fresh local database. The SQL comments record the password `password123`. Use them only on local or disposable databases.

| Email | Tenant | Role after seed | Notes |
| --- | --- | --- | --- |
| `demo@ecom360.local` | Demo Commerce SARL | Platform admin | `V31` sets `is_platform_admin`. Login `role` is `PLATFORM_ADMIN`. Seed subscription is plan `starter`. |
| `minabio@demo.local` | Minabio | `PROPRIETAIRE` | Seed subscription is plan `pro`. |
| `minabio_gestionnaire@demo.local` | Minabio | `GESTIONNAIRE` | Same Minabio tenant. |
| `minabio_caissier@demo.local` | Minabio | `CAISSIER` | Same Minabio tenant. |

`V6` and `V38` set `current_period_end` to the migrate date plus 15 days. After that date, login still succeeds, `planSlug` becomes null once lazy expiry runs, and tenant APIs return HTTP 402 until the subscription period is extended.

To exercise tenant role `PROPRIETAIRE` rather than platform-admin bypass, use `minabio@demo.local`.

## Unused session table

`V1` creates table `session` (`user_id`, `token_hash`, `ip_address`, `user_agent`, `expires_at`). `Session` and `SessionRepository` exist. No service writes or reads those rows. Revoking access means waiting for token expiry or rotating `JWT_SECRET`, which invalidates every outstanding token.

## Errors

| Condition | HTTP | Body |
| --- | --- | --- |
| Unknown email, inactive account, no membership, suspended business on login or refresh | 422 | ProblemDetail, title `Business Rule Violation` |
| Refresh token type is not `refresh` | 422 | ProblemDetail, detail `Invalid refresh token` |
| Expired or invalid refresh token posted to `/auth/refresh` | 401 | ProblemDetail, title `Unauthorized` |
| Missing, expired, or non-access Bearer token on a protected route | 401 | `{error, message, path}` |
| Validation failure on the request body | 400 | ProblemDetail, title `Validation Error` |

## Pitfalls

- `POST /api/v1/auth/register` is not implemented. Use demo-request approval, admin business creation, or the seed users.
- Login currently accepts any non-blank password for an active member, because the hash check is commented out.
- Email matching on login is exact. `Demo@ecom360.local` does not match the seed row `demo@ecom360.local`.
- A user in two businesses gets whichever accepted membership `findByUserId` returns first.
- Refresh can succeed after the membership is gone and return a token with a null `businessId`.
- `/auth/refresh` reports expiry as ProblemDetail 401. A protected route reports the same expired access token as the generic entry-point 401.
- `expiresIn` describes the access token only. Read the refresh lifetime from configuration.
- Seed subscriptions last 15 days from the first migrate. An old local database can log in and still receive 402 on tenant routes.
- `demo@ecom360.local` is a platform admin. Tenant permission tests should use a Minabio seed user.
- The `session` table is not part of login, refresh, or logout.

## Code map

| Piece | Path |
| --- | --- |
| HTTP API | `identity/infrastructure/web/AuthController.java` |
| Login, refresh, token issue | `identity/application/service/AuthService.java` |
| Sign and parse | `identity/infrastructure/security/JwtService.java` |
| Lifetimes and secret | `identity/infrastructure/security/JwtProperties.java`, `application.yml`, `application-prod.yml` |
| Bearer filter | `identity/infrastructure/security/JwtAuthenticationFilter.java` |
| 401 entry point | `identity/infrastructure/security/JwtAuthenticationEntryPoint.java` |
| Public paths | `identity/infrastructure/security/SecurityConfig.java` |
| Permission cache loaded onto the request | `identity/application/service/CachedRolePermissions.java` |
| Plan slug at issue time | `tenant/application/service/SubscriptionService.getPlanSlugForBusiness` |
| Unused session model | `identity/domain/model/Session.java` |
| Local users | `db/migration/V5__seed_users.sql`, `V31__seed_platform_admin.sql`, `V35__seed_minabio_users.sql` |
