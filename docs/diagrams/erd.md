# Entity Relationship Diagram

Logical model. In the database: `user_account` and `user_role` (M2-01), `auth_throttle` (M2-02), `spring_session` and `spring_session_attributes` (M2-03), `audit_log` (M2-04), `password_reset_token` (M2-05), `address` (M2-06), `shop` and `shop_history` (M3-02). `audit_log` has the drawn relation only in meaning, without a foreign key. `auth_throttle` has no relation on purpose: it knows only hashes. A session names its account inside a value, so the database knows no relation. Everything else is not implemented. The tables of M3 follow the design accepted on 2027-01-01, with all columns in [M3_PLAN.md](../M3_PLAN.md#8-domain-and-tables). Only key columns are shown; full constraints are in
[DATABASE_DESIGN.md](../DATABASE_DESIGN.md#2-tables).

```mermaid
erDiagram
    user_account ||--|{ user_role : has
    spring_session ||--|{ spring_session_attributes : holds
    user_account ||--o{ address : saves
    user_account ||--o| shop : owns
    user_account ||--o{ cart_item : holds
    user_account ||--o{ customer_order : places
    category |o--o{ category : contains
    category ||--o{ category_attribute : defines
    user_account ||--o{ password_reset_token : requests
    user_account |o--o{ audit_log : acts_in
    product ||--o{ product_history : reviewed_in
    shop ||--o{ shop_history : records
    category_attribute ||--o{ category_attribute_value : allows
    category_attribute_value |o--o{ product_option_value : names
    category ||--o{ product : classifies
    shop ||--o{ product : sells
    product ||--o{ product_option : defines
    product_option ||--|{ product_option_value : lists
    category_attribute |o--o{ product_option : controls
    product_option_value |o--o{ product_image : pictured_by
    product_option_value |o--o{ product_variant : first_value
    product_option_value |o--o{ product_variant : second_value
    product ||--|{ product_variant : offers
    product ||--o{ product_image : shows
    product_variant ||--o| inventory_item : stocked_as
    product_variant ||--o{ stock_movement : records
    product_variant ||--o{ cart_item : in
    product_variant ||--o{ order_item : bought_as
    customer_order ||--|{ seller_order : splits_into
    shop ||--o{ seller_order : fulfils
    seller_order ||--|{ order_item : contains
    seller_order ||--|{ order_status_history : logs
    customer_order ||--o| payment : paid_by
    payment ||--o{ payment_attempt : tries
    payment_attempt ||--o{ refund : returned_by
    seller_order |o--o{ refund : concerns

    user_account {
        uuid id PK
        text email UK
        text password_hash
        text display_name
        text status
        integer security_version
        timestamptz created_at
        timestamptz updated_at
    }
    user_role {
        uuid user_id PK, FK
        text role PK
        uuid grant_id UK "designed, V9"
        timestamptz created_at
    }
    auth_throttle {
        text scope PK
        bytea key_hash PK
        timestamptz window_start
        integer attempts
    }
    spring_session {
        char primary_id PK
        char session_id UK
        bigint creation_time
        bigint last_access_time
        integer max_inactive_interval
        bigint expiry_time
        varchar principal_name
    }
    spring_session_attributes {
        char session_primary_id PK, FK
        varchar attribute_name PK
        bytea attribute_bytes
    }
    password_reset_token {
        uuid id PK
        uuid user_id FK
        bytea token_hash UK
        timestamptz expires_at
        timestamptz used_at
        timestamptz created_at
    }
    category_attribute {
        uuid id PK
        uuid category_id FK
        text code
        text type
        boolean required
        boolean variant_option
        boolean retired
    }
    category_attribute_value {
        uuid category_attribute_id PK, FK
        text code PK
        text label
        boolean retired
    }
    shop {
        uuid id PK
        uuid owner_user_id FK
        text slug UK
        text status
        text proposed_name
        int review_revision
        bigint version
    }
    shop_history {
        uuid id PK
        uuid shop_id FK
        text action
        text reason
        uuid actor_id FK
    }
    product_history {
        uuid id PK
        uuid product_id FK
        text action
        int content_revision
        text reason
        uuid actor_id FK
    }
    product {
        uuid id PK
        uuid shop_id FK
        uuid category_id FK
        jsonb attributes
        text moderation_status
        text listing_status
        int content_revision
        int approved_content_revision
        boolean visible "calculated"
        bigint version
    }
    product_option {
        uuid product_id PK, FK
        smallint position PK
        uuid category_attribute_id FK
        text name
    }
    product_option_value {
        uuid id PK
        uuid product_id FK
        smallint option_position FK
        text code
        text label
    }
    product_variant {
        uuid id PK
        uuid product_id FK
        uuid option1_value_id FK
        uuid option2_value_id FK
        text sku
        bigint price_vnd
    }
    inventory_item {
        uuid variant_id PK
        int on_hand
        int reserved
    }
    customer_order {
        uuid id PK
        text order_code UK
        uuid customer_id FK
        text payment_method
        text idempotency_key
        bigint total_vnd
    }
    seller_order {
        uuid id PK
        uuid customer_order_id FK
        uuid shop_id FK
        text status
        int commission_rate_bps
        bigint commission_vnd
        timestamptz delivered_at
        timestamptz cod_collected_at
    }
    order_item {
        uuid id PK
        uuid seller_order_id FK
        uuid variant_id FK
        text product_name
        bigint unit_price_vnd
        int quantity
    }
    payment {
        uuid id PK
        uuid customer_order_id FK
        text provider
        bigint amount_vnd
        text status
        timestamptz expires_at
    }
    payment_attempt {
        uuid id PK
        uuid payment_id FK
        text gateway_ref UK
        text status
    }
    refund {
        uuid id PK
        uuid payment_attempt_id FK
        uuid seller_order_id FK
        bigint amount_vnd
        text status
    }
```
