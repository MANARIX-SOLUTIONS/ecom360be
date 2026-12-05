# EER diagram — ecom360be

Logical enhanced entity-relationship model of the PostgreSQL schema used by the Spring Boot API.

Extracted from Flyway `V1` through `V73` (`src/main/resources/db/migration`) and the JPA entities in `src/main/java`. Amounts are integers in XOF (FCFA). Primary keys are UUIDs (`gen_random_uuid()`, except `demo_request.id`, which is assigned by the application).

`purchase_order_payment` is mapped by JPA and used by the purchase-payment services. It has no `CREATE TABLE` in Flyway (same situation `sale_payment` was in before `V71`).

## How to read this

Crow’s foot notation in the Mermaid diagrams:

| Symbol | Participation |
| --- | --- |
| `\|\|` | exactly one |
| `\|o` | zero or one |
| `}o` | zero or more |
| `}\|` | one or more |

EER constructs that the schema actually uses:

- **Attributed associations.** A many-to-many link stored as its own entity, with a surrogate key and extra columns: `business_user`, `business_user_store`, `product_store_stock`, `notification_preference`.
- **Pure association.** `business_role_permission` has a composite primary key `(role_id, permission_id)` and no surrogate id.
- **Total participation of the child.** Lines, reminders, sessions, and payments cannot exist without their parent (`NOT NULL` foreign key). They still have their own UUID, so they are not textbook weak entities with a partial key.
- **Overlapping specialization of `users` (no subtype tables).** `is_platform_admin` marks a platform administrator. A row in `business_user` marks a tenant member. One person can be both.
- **Polymorphic reference (union).** `audit_log.entity_type` + `audit_log.entity_id` points at whatever entity the action touched. There is no foreign key.
- **Logical foreign keys.** Columns the application treats as references, without a `REFERENCES` constraint. Drawn in the diagrams and listed in [Logical foreign keys](#logical-foreign-keys).

Almost every mutable table has `created_at` and `updated_at` (`timestamptz`). Those columns are omitted from the diagrams and listed once per entity in the catalogue.

---

## 1. Platform, tenant, and billing

```mermaid
erDiagram
    PLATFORM_CONFIG {
        uuid id PK
        string key UK
        text value
    }

    FEATURE_FLAG {
        uuid id PK
        string key UK
        string label
        text description
        boolean is_enabled
    }

    PLAN {
        uuid id PK
        string slug UK
        string name
        int price_monthly
        int price_yearly
        int max_users
        int max_stores
        int max_products
        int max_sales_per_month
        int max_clients
        int max_suppliers
        int data_retention_months
        boolean is_active
    }

    BUSINESS {
        uuid id PK
        string name
        string email UK
        string phone
        text address
        string logo_url
        string tax_id
        string currency
        string locale
        string status
        string catalog_mode
        date trial_ends_at
        timestamptz trial_used_at
    }

    SUBSCRIPTION {
        uuid id PK
        uuid business_id FK
        uuid plan_id FK
        string billing_cycle
        string status
        date current_period_start
        date current_period_end
        boolean cancel_at_period_end
        date cancelled_at
        date expired_at
        date grace_period_ends_at
    }

    INVOICE {
        uuid id PK
        uuid business_id FK
        uuid subscription_id FK
        uuid payment_intent_id FK "logical, unique when set"
        string number UK
        int amount
        string status
        string payment_method
        string provider
        string external_ref
        date due_date
        date paid_at
    }

    SUBSCRIPTION_PAYMENT_INTENT {
        uuid id PK
        uuid business_id FK
        uuid plan_id FK
        uuid subscription_id FK
        uuid invoice_id FK "logical"
        uuid created_by_user_id FK "logical"
        string billing_cycle
        int amount
        string currency
        string provider
        string preferred_channel
        string status
        string external_token UK
        string external_ref
        string checkout_url
        string return_url
        timestamptz paid_at
        string failure_reason
        text metadata
    }

    SUBSCRIPTION_REMINDER_SENT {
        uuid id PK
        uuid subscription_id FK
        string reminder_kind
        date period_end
    }

    INVOICE_REMINDER_SENT {
        uuid id PK
        uuid invoice_id FK
        string reminder_kind
        date due_date
    }

    BUSINESS_PAYMENT_PROVIDER {
        uuid id PK
        uuid business_id FK
        string provider
        text api_key_enc
        text webhook_secret_enc
        string country
        string environment
        string webhook_token UK
        boolean enabled
    }

    PLAN ||--o{ SUBSCRIPTION : "priced_as"
    BUSINESS ||--o{ SUBSCRIPTION : "holds"
    BUSINESS ||--o{ INVOICE : "billed_on"
    SUBSCRIPTION ||--o{ INVOICE : "generates"
    SUBSCRIPTION ||--o{ SUBSCRIPTION_REMINDER_SENT : "reminds"
    INVOICE ||--o{ INVOICE_REMINDER_SENT : "reminds"
    BUSINESS ||--o{ SUBSCRIPTION_PAYMENT_INTENT : "checks_out"
    PLAN ||--o{ SUBSCRIPTION_PAYMENT_INTENT : "quoted_on"
    SUBSCRIPTION |o--o{ SUBSCRIPTION_PAYMENT_INTENT : "fulfilled_into"
    SUBSCRIPTION_PAYMENT_INTENT |o--o| INVOICE : "settles"
    BUSINESS ||--o{ BUSINESS_PAYMENT_PROVIDER : "configures_psp"
```

`PLAN` feature flags (all `boolean`, default false unless noted): `feature_expenses`, `feature_reports`, `feature_advanced_reports`, `feature_multi_payment`, `feature_export_pdf`, `feature_export_excel`, `feature_client_credits`, `feature_supplier_tracking`, `feature_role_management`, `feature_api`, `feature_custom_branding`, `feature_priority_support`, `feature_account_manager`, `feature_stock_alerts`, `feature_delivery_couriers`, `feature_global_view`, `feature_pos_online_payment`. `data_retention_months = 0` means unlimited.

`business.catalog_mode` is `PER_STORE` or `SHARED`. `business_payment_provider` is unique on `(business_id, provider)` and on `webhook_token`. `environment` is `test` or `live`. Reminder rows are unique on `(subscription_id, reminder_kind, period_end)` and `(invoice_id, reminder_kind, due_date)`.

`invoice.payment_intent_id` is unique when not null (`uq_invoice_payment_intent`). The reverse `subscription_payment_intent.invoice_id` is not constrained.

---

## 2. Identity, roles, and stores

```mermaid
erDiagram
    USERS {
        uuid id PK
        string full_name
        string email UK
        string phone
        string password_hash
        string avatar_url
        string locale
        boolean is_platform_admin
        boolean is_active
        timestamptz last_login_at
    }

    SESSION {
        uuid id PK
        uuid user_id FK
        string token_hash UK
        string ip_address
        text user_agent
        timestamptz expires_at
    }

    PASSWORD_RESET {
        uuid id PK
        uuid user_id FK
        string token_hash UK
        boolean used
        timestamptz expires_at
    }

    DEMO_REQUEST {
        uuid id PK
        string full_name
        string email
        string phone
        string business_name
        string password_hash
        text message
        string job_title
        string city
        string sector
        string status
        timestamptz reviewed_at
        uuid reviewed_by_user_id FK
        text rejection_reason
    }

    BUSINESS {
        uuid id PK
        string name
        string email UK
    }

    STORE {
        uuid id PK
        uuid business_id FK
        string name
        text address
        string phone
        boolean is_active
    }

    APP_PERMISSION {
        uuid id PK
        string code UK
        string label
        string category
        int sort_order
    }

    BUSINESS_ROLE {
        uuid id PK
        uuid business_id FK
        string code
        string name
        boolean is_system
    }

    BUSINESS_ROLE_PERMISSION {
        uuid role_id PK_FK
        uuid permission_id PK_FK
    }

    BUSINESS_USER {
        uuid id PK
        uuid business_id FK
        uuid user_id FK
        uuid role_id FK
        boolean is_active
        timestamptz invited_at
        timestamptz accepted_at
    }

    BUSINESS_USER_STORE {
        uuid id PK
        uuid business_user_id FK
        uuid store_id FK
    }

    NOTIFICATION_PREFERENCE {
        uuid id PK
        uuid user_id FK
        string type
        boolean enabled
    }

    USERS ||--o{ SESSION : "opens"
    USERS ||--o{ PASSWORD_RESET : "resets"
    USERS |o--o{ DEMO_REQUEST : "reviews"
    USERS ||--o{ BUSINESS_USER : "joins"
    USERS ||--o{ NOTIFICATION_PREFERENCE : "opts"
    BUSINESS ||--o{ BUSINESS_USER : "employs"
    BUSINESS ||--o{ STORE : "operates"
    BUSINESS ||--o{ BUSINESS_ROLE : "defines"
    BUSINESS_ROLE ||--o{ BUSINESS_USER : "assigned"
    BUSINESS_ROLE ||--o{ BUSINESS_ROLE_PERMISSION : "grants"
    APP_PERMISSION ||--o{ BUSINESS_ROLE_PERMISSION : "included_in"
    BUSINESS_USER ||--o{ BUSINESS_USER_STORE : "assigned_to"
    STORE ||--o{ BUSINESS_USER_STORE : "staffed_by"
```

Specialization (overlapping, same `users` row):

```mermaid
flowchart TB
    U["users"]
    U --> A["Platform administrator<br/>is_platform_admin = true"]
    U --> M["Tenant member<br/>one or more business_user rows"]
```

Uniqueness: `(business_id, user_id)` on `business_user`, `(business_id, code)` on `business_role`, `(business_user_id, store_id)` on `business_user_store`, `(user_id, type)` on `notification_preference`. Pending demo requests are unique on `lower(email)`.

`business_user.role` (the old varchar) was dropped in `V54`. Membership always points at `business_role`.

---

## 3. Catalogue and stock

```mermaid
erDiagram
    BUSINESS {
        uuid id PK
        string catalog_mode
    }

    STORE {
        uuid id PK
        uuid business_id FK
    }

    CATEGORY {
        uuid id PK
        uuid business_id FK
        string name
        string color
        int sort_order
        boolean is_active
    }

    PRODUCT {
        uuid id PK
        uuid business_id FK
        uuid store_id FK
        uuid category_id FK
        string name
        string sku
        string barcode
        text description
        int cost_price
        int sale_price
        string unit
        string image_url
        boolean is_active
    }

    PRODUCT_STORE_STOCK {
        uuid id PK
        uuid product_id FK
        uuid store_id FK
        int quantity
        int min_stock
    }

    STOCK_MOVEMENT {
        uuid id PK
        uuid product_id FK
        uuid store_id FK
        uuid user_id FK
        string type
        int quantity
        int quantity_before
        int quantity_after
        string reference
        text note
    }

    USERS {
        uuid id PK
    }

    BUSINESS ||--o{ CATEGORY : "classifies"
    BUSINESS ||--o{ PRODUCT : "owns"
    BUSINESS ||--o{ STORE : "operates"
    STORE ||--o{ PRODUCT : "owns_catalog_row"
    CATEGORY |o--o{ PRODUCT : "groups"
    PRODUCT ||--o{ PRODUCT_STORE_STOCK : "stocked_as"
    STORE ||--o{ PRODUCT_STORE_STOCK : "holds"
    PRODUCT ||--o{ STOCK_MOVEMENT : "moves"
    STORE ||--o{ STOCK_MOVEMENT : "at"
    USERS ||--o{ STOCK_MOVEMENT : "records"
```

`product.store_id` is the owning store (`V65`). In `SHARED` catalog mode the same business still stores each product on one store row; on-hand quantity lives in `product_store_stock`, unique on `(product_id, store_id)`.

Active products are unique on `(store_id, lower(trim(name)), sale_price)` (`V73`). Inactive rows stay out of that index so a name can be reused after archive. `category` has no parent. Archive is `category.is_active` / `product.is_active`, not a delete.

`stock_movement.reference` is a free string (sale or purchase reference). It is not a foreign key.

---

## 4. Sales, clients, delivery, and commerce ingestion

```mermaid
erDiagram
    BUSINESS {
        uuid id PK
    }

    STORE {
        uuid id PK
    }

    USERS {
        uuid id PK
    }

    CLIENT {
        uuid id PK
        uuid business_id FK
        string name
        string phone
        string email
        text address
        text notes
        int credit_balance
        boolean is_active
    }

    CLIENT_PAYMENT {
        uuid id PK
        uuid client_id FK
        uuid store_id FK
        uuid user_id FK
        int amount
        string payment_method
        text note
    }

    SALE {
        uuid id PK
        uuid business_id FK
        uuid store_id FK
        uuid user_id FK
        uuid client_id FK
        string receipt_number UK
        string payment_method
        int subtotal
        int discount_amount
        int total
        int amount_paid
        string payment_status
        date due_date
        int amount_received
        int change_given
        string status
        text note
    }

    SALE_LINE {
        uuid id PK
        uuid sale_id FK
        uuid product_id FK
        string product_name
        int quantity
        int unit_price
        int line_total
    }

    SALE_PAYMENT {
        uuid id PK
        uuid sale_id FK
        uuid business_id FK
        uuid store_id FK
        uuid user_id FK
        uuid client_payment_id FK "logical"
        int amount
        string payment_method
        string kind
        text note
    }

    SALE_PAYMENT_INTENT {
        uuid id PK
        uuid business_id FK
        uuid store_id FK
        uuid sale_id FK
        uuid user_id FK
        int amount
        string currency
        string provider
        string channel
        string status
        string external_token UK
        string checkout_url
        string failure_reason
        text metadata
        timestamptz paid_at
        timestamptz expires_at
    }

    PRODUCT {
        uuid id PK
    }

    LIVREUR {
        uuid id PK
        uuid business_id FK
        string name
        string phone
        string email
        boolean is_active
    }

    LIVRAISON {
        uuid id PK
        uuid business_id FK
        uuid courier_id FK
        uuid sale_id FK
        string status
        int parcels_count
        timestamptz delivered_at
        text notes
    }

    COMMERCE_CONNECTION {
        uuid id PK
        uuid business_id FK
        uuid store_id FK
        string source_type
        string label
        string incoming_token UK
        string hmac_secret
        boolean is_active
    }

    COMMERCE_ORDER_INGESTION_LOG {
        uuid id PK
        uuid connection_id FK
        uuid business_id FK
        uuid sale_id FK
        string source_type
        string external_order_id
        string status
        string payload_hash
        text raw_payload
        text error_message
    }

    BUSINESS ||--o{ CLIENT : "serves"
    BUSINESS ||--o{ SALE : "records"
    STORE ||--o{ SALE : "rings"
    USERS ||--o{ SALE : "sells"
    CLIENT |o--o{ SALE : "buys"
    SALE ||--o{ SALE_LINE : "contains"
    PRODUCT ||--o{ SALE_LINE : "sold_as"
    SALE ||--o{ SALE_PAYMENT : "collected_by"
    BUSINESS ||--o{ SALE_PAYMENT : "books"
    STORE ||--o{ SALE_PAYMENT : "at"
    USERS ||--o{ SALE_PAYMENT : "takes"
    CLIENT_PAYMENT |o--o{ SALE_PAYMENT : "allocates"
    CLIENT ||--o{ CLIENT_PAYMENT : "pays"
    STORE ||--o{ CLIENT_PAYMENT : "at"
    USERS ||--o{ CLIENT_PAYMENT : "records"
    SALE ||--o{ SALE_PAYMENT_INTENT : "checks_out"
    BUSINESS ||--o{ LIVREUR : "employs"
    LIVREUR ||--o{ LIVRAISON : "delivers"
    BUSINESS ||--o{ LIVRAISON : "ships"
    SALE |o--o{ LIVRAISON : "fulfills"
    BUSINESS ||--o{ COMMERCE_CONNECTION : "connects"
    STORE ||--o{ COMMERCE_CONNECTION : "receives_into"
    COMMERCE_CONNECTION ||--o{ COMMERCE_ORDER_INGESTION_LOG : "ingests"
    SALE |o--o{ COMMERCE_ORDER_INGESTION_LOG : "becomes"
```

JPA names: `livreur` is `Courier`, `livraison` is `Delivery`.

`sale_line.product_name` and `unit_price` are snapshots. `livraison.sale_id` and `commerce_order_ingestion_log.sale_id` use `ON DELETE SET NULL`. `livraison.status` is `delivered`, `failed`, or `cancelled`. `sale_payment_intent.status` is `pending`, `paid`, `failed`, `expired`, `cancelled`, or `manual`.

---

## 5. Suppliers and purchases

```mermaid
erDiagram
    BUSINESS {
        uuid id PK
    }

    STORE {
        uuid id PK
    }

    USERS {
        uuid id PK
    }

    PRODUCT {
        uuid id PK
    }

    SUPPLIER {
        uuid id PK
        uuid business_id FK
        string name
        string phone
        string email
        text address
        string zone
        int balance
        boolean is_active
    }

    PURCHASE_ORDER {
        uuid id PK
        uuid business_id FK
        uuid supplier_id FK
        uuid store_id FK
        uuid user_id FK
        string reference UK
        string status
        int total_amount
        int amount_paid
        string payment_status
        date due_date
        date expected_date
        date received_date
        text note
    }

    PURCHASE_ORDER_LINE {
        uuid id PK
        uuid purchase_order_id FK
        uuid product_id FK
        int quantity
        int unit_cost
        int line_total
    }

    SUPPLIER_PAYMENT {
        uuid id PK
        uuid supplier_id FK
        uuid user_id FK
        int amount
        string payment_method
        text note
    }

    PURCHASE_ORDER_PAYMENT {
        uuid id PK
        uuid purchase_order_id FK "logical"
        uuid business_id FK "logical"
        uuid store_id FK "logical"
        uuid user_id FK "logical"
        uuid supplier_payment_id FK "logical"
        int amount
        string payment_method
        string kind
        text note
    }

    BUSINESS ||--o{ SUPPLIER : "buys_from"
    BUSINESS ||--o{ PURCHASE_ORDER : "places"
    SUPPLIER ||--o{ PURCHASE_ORDER : "fulfills"
    STORE ||--o{ PURCHASE_ORDER : "receives"
    USERS ||--o{ PURCHASE_ORDER : "creates"
    PURCHASE_ORDER ||--o{ PURCHASE_ORDER_LINE : "contains"
    PRODUCT ||--o{ PURCHASE_ORDER_LINE : "ordered"
    SUPPLIER ||--o{ SUPPLIER_PAYMENT : "is_paid"
    USERS ||--o{ SUPPLIER_PAYMENT : "records"
    PURCHASE_ORDER ||--o{ PURCHASE_ORDER_PAYMENT : "settled_by"
    SUPPLIER_PAYMENT |o--o{ PURCHASE_ORDER_PAYMENT : "allocates"
    BUSINESS ||--o{ PURCHASE_ORDER_PAYMENT : "books"
    STORE ||--o{ PURCHASE_ORDER_PAYMENT : "at"
    USERS ||--o{ PURCHASE_ORDER_PAYMENT : "takes"
```

`supplier.balance` is what the business owes the supplier. A supplier-level payment (`supplier_payment`) can be split onto orders through `purchase_order_payment.supplier_payment_id`.

---

## 6. Expenses, notifications, audit, and API extensions

```mermaid
erDiagram
    BUSINESS {
        uuid id PK
    }

    STORE {
        uuid id PK
    }

    USERS {
        uuid id PK
    }

    EXPENSE_CATEGORY {
        uuid id PK
        uuid business_id FK
        string name
        string color
        int sort_order
        boolean is_active
    }

    EXPENSE {
        uuid id PK
        uuid business_id FK
        uuid store_id FK
        uuid user_id FK
        uuid category_id FK
        int amount
        text description
        date expense_date
        string receipt_url
        timestamptz deleted_at
    }

    NOTIFICATION {
        uuid id PK
        uuid business_id FK
        uuid user_id FK
        string type
        string title
        text body
        string action_url
        boolean is_read
        timestamptz read_at
    }

    AUDIT_LOG {
        uuid id PK
        uuid business_id FK
        uuid user_id FK
        string action
        string entity_type
        uuid entity_id
        jsonb changes
        string ip_address
        string request_id
    }

    WEBHOOK {
        uuid id PK
        uuid business_id FK
        string url
        string events
        string secret_hash
        boolean is_active
    }

    API_KEY {
        uuid id PK
        uuid business_id FK
        string key_hash UK
        string label
        string permissions
        date expires_at
        boolean is_active
    }

    BUSINESS ||--o{ EXPENSE_CATEGORY : "defines"
    BUSINESS ||--o{ EXPENSE : "incurs"
    EXPENSE_CATEGORY ||--o{ EXPENSE : "classifies"
    STORE |o--o{ EXPENSE : "attributed_to"
    USERS ||--o{ EXPENSE : "records"
    BUSINESS |o--o{ NOTIFICATION : "scopes"
    USERS ||--o{ NOTIFICATION : "receives"
    BUSINESS |o--o{ AUDIT_LOG : "scopes"
    USERS |o--o{ AUDIT_LOG : "acts"
    BUSINESS ||--o{ WEBHOOK : "subscribes"
    BUSINESS ||--o{ API_KEY : "issues"
```

`expense.deleted_at` is the archive flag (`V72`). `expense.store_id` is null for a business-wide expense. `notification.business_id` is null for a platform-wide notice. `audit_log.entity_id` is the polymorphic union described above; `request_id` correlates the HTTP request (`V47`).

`webhook.events` is one varchar of comma-separated event names, not a child table.

---

## Relationship catalogue

Cardinality is read from the foreign-key column: the child side is many, the parent side is one. “0..1” means the child’s foreign key is nullable.

| Child | Parent | Column | Card. (parent → child) | On delete |
| --- | --- | --- | --- | --- |
| subscription | business | business_id | 1 → 0..* | restrict |
| subscription | plan | plan_id | 1 → 0..* | restrict |
| invoice | business | business_id | 1 → 0..* | restrict |
| invoice | subscription | subscription_id | 1 → 0..* | restrict |
| invoice | subscription_payment_intent | payment_intent_id | 0..1 → 0..1 | none (logical, unique) |
| subscription_payment_intent | business | business_id | 1 → 0..* | restrict |
| subscription_payment_intent | plan | plan_id | 1 → 0..* | restrict |
| subscription_payment_intent | subscription | subscription_id | 0..1 → 0..* | restrict |
| subscription_payment_intent | invoice | invoice_id | 0..1 → 0..* | none (logical) |
| subscription_payment_intent | users | created_by_user_id | 0..1 → 0..* | none (logical) |
| subscription_reminder_sent | subscription | subscription_id | 1 → 0..* | cascade |
| invoice_reminder_sent | invoice | invoice_id | 1 → 0..* | cascade |
| business_payment_provider | business | business_id | 1 → 0..* | cascade |
| business_user | business | business_id | 1 → 0..* | restrict |
| business_user | users | user_id | 1 → 0..* | restrict |
| business_user | business_role | role_id | 1 → 0..* | restrict |
| business_role | business | business_id | 1 → 0..* | cascade |
| business_role_permission | business_role | role_id | 1 → 0..* | cascade |
| business_role_permission | app_permission | permission_id | 1 → 0..* | cascade |
| business_user_store | business_user | business_user_id | 1 → 0..* | cascade |
| business_user_store | store | store_id | 1 → 0..* | cascade |
| session | users | user_id | 1 → 0..* | restrict |
| password_reset | users | user_id | 1 → 0..* | restrict |
| notification_preference | users | user_id | 1 → 0..* | cascade |
| demo_request | users | reviewed_by_user_id | 0..1 → 0..* | restrict |
| store | business | business_id | 1 → 0..* | restrict |
| category | business | business_id | 1 → 0..* | restrict |
| product | business | business_id | 1 → 0..* | restrict |
| product | store | store_id | 1 → 0..* | restrict |
| product | category | category_id | 0..1 → 0..* | restrict |
| product_store_stock | product | product_id | 1 → 0..* | restrict |
| product_store_stock | store | store_id | 1 → 0..* | restrict |
| stock_movement | product | product_id | 1 → 0..* | restrict |
| stock_movement | store | store_id | 1 → 0..* | restrict |
| stock_movement | users | user_id | 1 → 0..* | restrict |
| client | business | business_id | 1 → 0..* | restrict |
| client_payment | client | client_id | 1 → 0..* | restrict |
| client_payment | store | store_id | 1 → 0..* | restrict |
| client_payment | users | user_id | 1 → 0..* | restrict |
| sale | business | business_id | 1 → 0..* | restrict |
| sale | store | store_id | 1 → 0..* | restrict |
| sale | users | user_id | 1 → 0..* | restrict |
| sale | client | client_id | 0..1 → 0..* | restrict |
| sale_line | sale | sale_id | 1 → 0..* | restrict |
| sale_line | product | product_id | 1 → 0..* | restrict |
| sale_payment | sale | sale_id | 1 → 0..* | restrict |
| sale_payment | business | business_id | 1 → 0..* | restrict |
| sale_payment | store | store_id | 1 → 0..* | restrict |
| sale_payment | users | user_id | 1 → 0..* | restrict |
| sale_payment | client_payment | client_payment_id | 0..1 → 0..* | none (logical) |
| sale_payment_intent | business | business_id | 1 → 0..* | restrict |
| sale_payment_intent | store | store_id | 1 → 0..* | restrict |
| sale_payment_intent | sale | sale_id | 1 → 0..* | restrict |
| sale_payment_intent | users | user_id | 1 → 0..* | restrict |
| livreur | business | business_id | 1 → 0..* | cascade |
| livraison | business | business_id | 1 → 0..* | cascade |
| livraison | livreur | courier_id | 1 → 0..* | cascade |
| livraison | sale | sale_id | 0..1 → 0..* | set null |
| commerce_connection | business | business_id | 1 → 0..* | cascade |
| commerce_connection | store | store_id | 1 → 0..* | cascade |
| commerce_order_ingestion_log | commerce_connection | connection_id | 1 → 0..* | cascade |
| commerce_order_ingestion_log | business | business_id | 1 → 0..* | cascade |
| commerce_order_ingestion_log | sale | sale_id | 0..1 → 0..* | set null |
| supplier | business | business_id | 1 → 0..* | restrict |
| purchase_order | business | business_id | 1 → 0..* | restrict |
| purchase_order | supplier | supplier_id | 1 → 0..* | restrict |
| purchase_order | store | store_id | 1 → 0..* | restrict |
| purchase_order | users | user_id | 1 → 0..* | restrict |
| purchase_order_line | purchase_order | purchase_order_id | 1 → 0..* | restrict |
| purchase_order_line | product | product_id | 1 → 0..* | restrict |
| supplier_payment | supplier | supplier_id | 1 → 0..* | restrict |
| supplier_payment | users | user_id | 1 → 0..* | restrict |
| purchase_order_payment | purchase_order | purchase_order_id | 1 → 0..* | none (JPA, no Flyway FK) |
| purchase_order_payment | business | business_id | 1 → 0..* | none (JPA, no Flyway FK) |
| purchase_order_payment | store | store_id | 1 → 0..* | none (JPA, no Flyway FK) |
| purchase_order_payment | users | user_id | 1 → 0..* | none (JPA, no Flyway FK) |
| purchase_order_payment | supplier_payment | supplier_payment_id | 0..1 → 0..* | none (JPA, no Flyway FK) |
| expense_category | business | business_id | 1 → 0..* | restrict |
| expense | business | business_id | 1 → 0..* | restrict |
| expense | store | store_id | 0..1 → 0..* | restrict |
| expense | users | user_id | 1 → 0..* | restrict |
| expense | expense_category | category_id | 1 → 0..* | restrict |
| notification | business | business_id | 0..1 → 0..* | restrict |
| notification | users | user_id | 1 → 0..* | restrict |
| audit_log | business | business_id | 0..1 → 0..* | restrict |
| audit_log | users | user_id | 0..1 → 0..* | restrict |
| webhook | business | business_id | 1 → 0..* | restrict |
| api_key | business | business_id | 1 → 0..* | restrict |

“Restrict” is PostgreSQL’s default when `ON DELETE` is omitted: the parent cannot be removed while children exist.

Standalone entities (no foreign keys): `platform_config`, `feature_flag`, `plan` (parents only), `app_permission` (parent only), `users` (parent only, aside from the optional review link).

## Logical foreign keys

| Column | Intended target | Enforced in SQL |
| --- | --- | --- |
| invoice.payment_intent_id | subscription_payment_intent.id | unique index only |
| subscription_payment_intent.invoice_id | invoice.id | no |
| subscription_payment_intent.created_by_user_id | users.id | no |
| sale_payment.client_payment_id | client_payment.id | no |
| purchase_order_payment.* | purchase_order, business, store, users, supplier_payment | no Flyway table |
| audit_log.entity_id | row of audit_log.entity_type | no |
| stock_movement.reference | document number, not an id | no |

## Attribute catalogue

Timestamps: `created_at` is present on every table below except `product_store_stock` (`updated_at` only), `purchase_order_line`, `sale_line`, and `business_role_permission` (neither). `updated_at` is absent on append-only rows: invoices, sessions, password resets, categories, stock movements, payments, sale lines, notifications, audit logs, api keys, ingestion logs, reminders, demo requests.

| Entity | Attributes beyond id, timestamps, and FKs |
| --- | --- |
| platform_config | key UK, value |
| feature_flag | key UK, label, description, is_enabled |
| plan | slug UK, name, prices, six `max_*` limits, `data_retention_months`, 18 `feature_*` flags, is_active |
| business | name, email UK, phone, address, logo_url, tax_id, currency, locale, status, catalog_mode, trial_ends_at, trial_used_at |
| subscription | billing_cycle, status, current_period_start, current_period_end, cancel_at_period_end, cancelled_at, expired_at, grace_period_ends_at |
| invoice | number UK, amount, status, payment_method, provider, external_ref, due_date, paid_at |
| subscription_payment_intent | billing_cycle, amount, currency, provider, preferred_channel, status, external_token UK, external_ref, checkout_url, return_url, paid_at, failure_reason, metadata |
| subscription_reminder_sent | reminder_kind, period_end; unique with subscription_id |
| invoice_reminder_sent | reminder_kind, due_date; unique with invoice_id |
| business_payment_provider | provider, api_key_enc, webhook_secret_enc, country, environment, webhook_token UK, enabled |
| users | full_name, email UK, phone, password_hash, avatar_url, locale, is_platform_admin, is_active, last_login_at |
| session | token_hash UK, ip_address, user_agent, expires_at |
| password_reset | token_hash UK, used, expires_at |
| demo_request | full_name, email, phone, business_name, password_hash, message, job_title, city, sector, status, reviewed_at, rejection_reason |
| store | name, address, phone, is_active |
| app_permission | code UK, label, category, sort_order |
| business_role | code, name, is_system; unique (business_id, code) |
| business_role_permission | composite PK only |
| business_user | is_active, invited_at, accepted_at; unique (business_id, user_id) |
| business_user_store | unique (business_user_id, store_id) |
| notification_preference | type, enabled; unique (user_id, type) |
| category | name, color, sort_order, is_active |
| product | name, sku, barcode, description, cost_price, sale_price, unit, image_url, is_active |
| product_store_stock | quantity, min_stock; unique (product_id, store_id) |
| stock_movement | type, quantity, quantity_before, quantity_after, reference, note |
| client | name, phone, email, address, notes, credit_balance, is_active |
| client_payment | amount, payment_method, note |
| sale | receipt_number UK, payment_method, subtotal, discount_amount, total, amount_paid, payment_status, due_date, amount_received, change_given, status, note |
| sale_line | product_name, quantity, unit_price, line_total |
| sale_payment | amount, payment_method, kind, note |
| sale_payment_intent | amount, currency, provider, channel, status, external_token UK, checkout_url, failure_reason, metadata, paid_at, expires_at |
| livreur | name, phone, email, is_active |
| livraison | status, parcels_count, delivered_at, notes |
| commerce_connection | source_type, label, incoming_token UK, hmac_secret, is_active |
| commerce_order_ingestion_log | source_type, external_order_id, status, payload_hash, raw_payload, error_message |
| supplier | name, phone, email, address, zone, balance, is_active |
| purchase_order | reference UK, status, total_amount, amount_paid, payment_status, due_date, expected_date, received_date, note |
| purchase_order_line | quantity, unit_cost, line_total |
| supplier_payment | amount, payment_method, note |
| purchase_order_payment | amount, payment_method, kind, note |
| expense_category | name, color, sort_order, is_active |
| expense | amount, description, expense_date, receipt_url, deleted_at |
| notification | type, title, body, action_url, is_read, read_at |
| audit_log | action, entity_type, entity_id, changes jsonb, ip_address, request_id |
| webhook | url, events, secret_hash, is_active |
| api_key | key_hash UK, label, permissions, expires_at, is_active |

## Source

- Schema migrations: `src/main/resources/db/migration/V1__initial_schema.sql` through `V73__product_name_store_sale_price_unique.sql`.
- JPA-only table: `com.ecom360.supplier.domain.model.PurchaseOrderPayment`.
- The older diagrams in `docs/ARCHITECTURE.md` and `ecom360/ER_DIAGRAM.md` still describe the V1 shape (`category.parent_id`, `business_user.role`, no delivery, commerce, roles, or payment-intent tables). This file is the one aligned with the current backend.
