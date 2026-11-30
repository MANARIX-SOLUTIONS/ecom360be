# Business users, invites, and store assignment

Tenant team routes live under `/api/v1/business/users` and `/api/v1/roles`. They use the JWT `businessId`. There is no `X-Business-Id` override.

`SubscriptionRequiredFilter` runs before these controllers. With no `trialing` or `active` subscription whose `currentPeriodEnd` is today or later, the response is HTTP 402:

```json
{"code":"SUBSCRIPTION_REQUIRED","message":"Votre période d'essai est terminée. Veuillez souscrire à un plan pour continuer."}
```

The filter does not write. `/api/v1/admin/**` skips it and requires `ROLE_PLATFORM_ADMIN`.

A new business starts on the `pro` plan while `trialing`, so tenant invite gates follow that row until the plan changes.

## Who can call the tenant routes

Permission check is `RolePermissionService.require`. A platform-admin principal skips the permission check. Everyone else needs a non-null `roleId` whose cached codes contain the permission. A principal that is not a platform admin and has no `businessId` is 403 `Business context required` before that check.

| Route | Permission |
| --- | --- |
| `GET /api/v1/business/users` | `BUSINESS_USERS_READ` |
| `POST /api/v1/business/users` | `BUSINESS_USERS_CREATE` |
| `GET /api/v1/business/users/{id}/stores` | `BUSINESS_USERS_READ` |
| `PUT /api/v1/business/users/{id}/stores` | `BUSINESS_USERS_UPDATE` |
| `GET /api/v1/roles` | `BUSINESS_USERS_READ` |
| `POST /api/v1/roles` | `BUSINESS_USERS_UPDATE` |
| `POST /api/v1/roles/{id}/permissions` | `BUSINESS_USERS_UPDATE` |

V54 backfill and `BusinessRoleBootstrapService` agree on these four codes:

| Role | Team permissions |
| --- | --- |
| `PROPRIETAIRE` | all four, including `BUSINESS_USERS_DELETE` |
| `GESTIONNAIRE` | create, read, update. Not delete. |
| `CAISSIER` | none |

`BUSINESS_USERS_DELETE` is never checked. There is no tenant endpoint to remove a member, deactivate a membership, or change a member's role.

Navigation keys `settings:users` and `settings:roles` require `BUSINESS_USERS_READ`. A caissier does not receive that code, so the failure on these routes is 403 `Accès refusé : permission BUSINESS_USERS_* requise pour votre rôle`, not the plan message.

## List members

`GET /api/v1/business/users` returns a raw array of active `business_user` rows only (`isActive = true`). It is not paged. Each item is:

| Field | Source |
| --- | --- |
| `id` | `business_user.id` |
| `userId` | `users.id` |
| `fullName`, `email` | user row. A missing user row fails the whole list with 404. |
| `role` | role `code` |
| `roleName` | role display name |
| `isActive` | membership flag |

Assigned stores are not included. Call `GET /api/v1/business/users/{id}/stores` for those.

## Invite

`POST /api/v1/business/users` with:

```json
{"email":"ada@example.com","role":"caissier"}
```

Both fields are required. `email` max 255, `role` max 50. Success is HTTP 201 and the same shape as a list item. The handler does not write an audit row.

### Plan gates

Gates run only when `SubscriptionService.getPlanForBusiness` resolves a plan. That is the newest `trialing` or `active` subscription that is still inside its period, then the plan row. A subscription whose plan id does not resolve skips both checks below. The 402 filter still requires a current access-granting row, and it does not load the plan.

Seeded limits after V32 (later migrations do not change these columns):

| Plan | `max_users` | `feature_role_management` |
| --- | --- | --- |
| `starter` | 2 | false |
| `pro` (also the trial plan) | 5 | false |
| `business` | 0 (unlimited) | true |

`max_users` counts active memberships, including the caller. `0` is unlimited. At the cap the response is 422:

`Limite du plan atteinte : maximum {n} utilisateur(s). Passez à un plan supérieur.`

When `feature_role_management` is not true, the role is normalized and any code other than `CAISSIER` is 422:

`Sur votre plan, seuls les comptes Caissier peuvent être invités. Passez au plan Business pour inviter des gestionnaires.`

This check happens before the role row is loaded. On starter and pro, an unknown non-cashier code returns that plan sentence, not `Rôle inconnu`.

`RoleCodeNormalizer` trims and uppercases, then maps synonyms:

| Input | Code used for the flag and the lookup |
| --- | --- |
| `proprietaire`, `propriétaire`, `admin` | `PROPRIETAIRE` |
| `gestionnaire`, `manager` | `GESTIONNAIRE` |
| `caissier`, `seller` | `CAISSIER` |
| anything else | the trimmed uppercase string |

The lookup is `business_role` for this business and that code. A missing row is 422 `Rôle inconnu pour cette entreprise: {code}`. A custom role is invited by its generated code (below), not by its display name. Business plan can invite `PROPRIETAIRE`. Nothing stops a second owner.

### New email versus existing email

Lookup is `UserRepository.findByEmail` on the raw address. It is not trimmed or lowercased. The `users.email` unique constraint is case-sensitive.

When no user exists:

1. A user is created. `fullName` is the address local-part (or `Invité` when there is no `@`). Locale is `fr`. The user is active and not a platform admin.
2. A random password is hashed and stored. It is not returned and not included in the email.
3. A password-reset token is stored, valid for 24 hours. The email links to `{app.url}/reset-password?token={raw}`. `app.url` is `APP_URL`, default `http://localhost:5173`.
4. Subject is `360 PME Commerce — Invitation à rejoindre {businessName}`. Unknown business id uses the label `l'entreprise`.

Default `spring.mail.host` is `maildev`. Prod `MAIL_HOST` defaults to empty. If send throws, or no `JavaMailSender` bean exists, `EmailService` logs the body and the invite still commits.

When the email already exists, no message is sent and the name is left unchanged. The membership is still created.

`acceptedAt` is set to now in `BusinessUser.create`. There is no pending-invite state. `isAccepted()` is true immediately.

An existing membership for the same business and user, active or not, is HTTP 409:

`User already exists: {email} is already a member`

The unique key is `(business_id, user_id)`. The same email can be a member of another business.

## What login does with that membership

`AuthService.login` loads the user by email, rejects `users.is_active = false` with 422 `Account is deactivated`, and then does not compare `passwordHash`. The comparison is commented out.

It then takes the first `business_user` for that user with `acceptedAt` and `isActive` set. The query has no `ORDER BY`. A person in more than one business gets whichever row the database returns first. There is no switch-business endpoint. Refresh ignores the refresh token's `businessId` and selects a membership the same way. If none is active it still issues a token with a null business id.

The JWT carries `roleId`. Permission checks use that id, not a fresh read of `business_user`, until the next login or refresh.

## Store assignment

`PUT /api/v1/business/users/{businessUserId}/stores` replaces the set:

```json
{"storeIds":["0c72c9d6-ec4b-4b6f-a1af-68776cc320d7"]}
```

`storeIds` is required. Empty array deletes every `business_user_store` row for that member. A business user in another tenant is 404 `BusinessUser`. A store that is missing or belongs to another business is 404 `Store`. Inactive stores are accepted. Duplicate ids hit the `(business_user_id, store_id)` unique key and surface as HTTP 500 `An unexpected error occurred`.

The response is the assigned stores after the write, including inactive ones that still belong to the business. Order is repository order. There is no audit row. The call evicts the entire `stores` cache (10-minute Caffeine TTL from `CacheConfig`).

Empty assignment means "no filter". The only read that applies the table is `GET /api/v1/stores` (`CachedLookups.storesForUser`):

- no `business_user` row, or zero assignment rows: all **active** stores of the business;
- one or more assignment rows: active stores whose id is in that set.

`GET /api/v1/stores/{id}`, store update, store delete, sales, stock, and the rest of the API do not read `business_user_store`. Assignment does not scope those writes. `GET /api/v1/business/users/{id}/stores` returns the raw assignments and does not use the cache.

## Custom roles

`POST /api/v1/roles` with `{"name":"Chef de caisse"}` requires `BUSINESS_USERS_UPDATE` and does **not** read `feature_role_management`. Starter and pro can create roles they cannot invite until the plan is `business` (or a platform admin invites them).

The code is `CUSTOM_` plus the name uppercased, with non `A-Z0-9` runs turned into `_`, trimmed, and cut at 40 characters. An empty stem becomes `CUSTOM_ROLE`. Collisions append `_1`, `_2`, and so on. Accented letters are stripped, so `Équipe` becomes `CUSTOM_ROLE`. The row is `is_system = false`. HTTP 201 returns the role with an empty permission list. There is no rename or delete.

`POST /api/v1/roles/{id}/permissions` replaces every permission on that role, including system roles. There is no `is_system` guard.

```json
{"permissionCodes":["SALES_CREATE","SALES_READ"]}
```

`permissionCodes` is required. Null is treated as empty and clears the role. Codes are trimmed and must match `app_permission.code` exactly (uppercase). An unknown code is 422 `Permission inconnue: {code}`. A duplicate code in one body hits the primary key and becomes HTTP 500. The in-memory permission cache for that `roleId` is evicted, so tokens that already carry this role see the new set on the next request. No audit row is written.

`GET /api/v1/roles` lists every role for the business, ordered by code, each with its permission codes.

## Platform admin

These routes are outside the 402 filter.

| Method | Path | Effect |
| --- | --- | --- |
| `POST` | `/api/v1/admin/users/invite` | Create or attach a user |
| `PATCH` | `/api/v1/admin/users/{id}/status` | Set `users.is_active` from `{"active":true\|false}` |
| `GET` | `/api/v1/admin/businesses/{businessId}/members` | All memberships, active and inactive, with permission codes |
| `GET` | `/api/v1/admin/businesses/{businessId}/roles` | Role options |
| `PATCH` | `/api/v1/admin/businesses/{businessId}/members/{businessUserId}/role` | Change `role_id` |
| `PATCH` | `/api/v1/admin/businesses/{businessId}/roles/{roleId}/permissions` | Replace permissions, same rules as the tenant route, and write an audit `UPDATE` on `BusinessRole` |

Admin invite body:

```json
{
  "email":"ada@example.com",
  "fullName":"Ada Lovelace",
  "role":"gestionnaire",
  "businessId":"..."
}
```

Differences from the tenant invite:

- `fullName` is required and used only when the user row is created. Existing users keep their name.
- No invitation email, no reset token. The generated password is discarded.
- `feature_role_management` is not checked. A starter business can receive a `GESTIONNAIRE` or a custom role code.
- User cap uses the newest `active` or `trialing` subscription and does **not** ignore a past `currentPeriodEnd`. A missing subscription or missing plan skips the cap. The 422 text is `Limite du plan atteinte : maximum {n} utilisateur(s) pour cette entreprise.`
- Role mapping lowercases first. The value `all` becomes `CAISSIER` (it passes `@NotBlank`). Other synonyms match the tenant table. Any other string is uppercased and looked up. A missing role is 404 `Role`, not 422.
- Duplicate membership is 409 `User already exists: {email} est déjà membre de cette entreprise`.
- No audit row.

`PATCH .../members/{id}/role` trims and uppercases `roleCode` with no synonym table, so `manager` looks up `MANAGER` and 404s. Demoting the last **active** `PROPRIETAIRE` is 422 `Impossible de retirer le dernier rôle Administrateur de cette entreprise.` The member's existing JWT keeps the old `roleId` until login or refresh. This call audits `UPDATE` / `BusinessUser`.

`PATCH /api/v1/admin/users/{id}/status` disables the **user**, not the membership. The `business_user` row stays active, so the seat still counts toward `max_users`. Login then returns `Account is deactivated`. Re-invite is still 409 because the membership row remains.

## Seats and usage

`GET /api/v1/subscription/usage` counts active memberships the same way invite does (`SubscriptionUsageService`). Disabling the user account does not decrement it. Inactive membership rows would, but no current writer sets `business_user.is_active` to false.

## Codepaths

- `BusinessUserController`, `BusinessUserService`, `InviteUserRequest`, `AssignStoresRequest`, `BusinessUser`, `BusinessUserStore`
- `RoleController`, `RoleManagementService`, `RoleCodeNormalizer`, `BusinessRole`, `BusinessRoleBootstrapService`
- `AdminUserController`, `AdminUserService`, `AdminBusinessMemberController`, `AdminBusinessMemberService`, `AdminBusinessRoleService`
- `CachedLookups.storesForUser`, `StoreService.list`, `CacheConfig`
- `AuthService.login`, `AuthService.refreshToken`, `AuthService.createPasswordResetToken`, `EmailService.sendInvitationEmail`
- `SubscriptionService.getPlanForBusiness`, `SubscriptionService.createTrialForNewBusiness`, `SubscriptionRequiredFilter`
- `RolePermissionService`, `CachedRolePermissions`, `NavigationPermissionRules`
- V32 plan seeds, V54 role grants, `SecurityConfig` admin matcher
