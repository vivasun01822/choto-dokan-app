# 3. Database schema

Room database `choto_dokan.db`, version **1**. Timestamps are `Long` epoch milliseconds. Money columns end in `_paisa` and are `INTEGER` (`Long`). Booleans are `INTEGER` 0/1.

The exact schema Room builds is committed as JSON in `app/schemas/com.chotodokan.app.data.db.AppDatabase/<version>.json` (implemented in M2). CI fails if that file differs from what the code generates.

## 3.1 ER diagram
```mermaid
erDiagram
  products ||--o{ invoice_items : "referenced by (optional)"
  customers ||--o{ invoices : "has"
  customers ||--o{ customer_payments : "pays"
  invoices ||--|{ invoice_items : "contains"
  invoices ||--o{ customer_payments : "optionally linked"
  products {
    long id PK
    string name
    long sale_price_paisa
    long cost_price_paisa
    string unit
    string image_file
    bool is_active
    long created_at
    long updated_at
  }
  customers {
    long id PK
    string name
    string phone
    string address
    bool is_active
    long created_at
    long updated_at
  }
  invoices {
    long id PK
    string invoice_number UK
    long customer_id FK
    string customer_name_snapshot
    string customer_phone_snapshot
    long invoice_date
    long subtotal_paisa
    long discount_paisa
    long total_paisa
    long paid_paisa
    string status
    long cancelled_at
    string cancel_reason
    string note
    long created_at
  }
  invoice_items {
    long id PK
    long invoice_id FK
    long product_id
    string product_name_snapshot
    string unit_snapshot
    int quantity
    long unit_price_paisa
    long unit_cost_paisa
    long line_total_paisa
  }
  customer_payments {
    long id PK
    long customer_id FK
    long invoice_id FK
    long amount_paisa
    long paid_at
    string note
    long created_at
  }
  calculations {
    long id PK
    string expression
    string result_text
    long created_at
  }
```

## 3.2 Tables

### products
| Column | Type | Rules |
|---|---|---|
| id | INTEGER PK autoincrement | |
| name | TEXT NOT NULL | trimmed, 1–100 chars |
| sale_price_paisa | INTEGER NOT NULL | ≥ 0 |
| cost_price_paisa | INTEGER NOT NULL | ≥ 0 |
| unit | TEXT NOT NULL | default "পিস" (পিস, ডজন, সেট, জোড়া, কেজি) |
| image_file | TEXT NULL | file name inside `product_images/` (`<uuid>.jpg`); the file is deleted when the photo is replaced or removed, never when the product is archived |
| is_active | INTEGER NOT NULL | 1 = visible; 0 = archived (never deleted once used) |
| created_at, updated_at | INTEGER NOT NULL | |
Indexes: `name`, `is_active`.

### customers
| Column | Type | Rules |
|---|---|---|
| id | INTEGER PK | |
| name | TEXT NOT NULL | 1–100 chars |
| phone | TEXT NULL | digits only, stored ASCII |
| address | TEXT NULL | |
| is_active | INTEGER NOT NULL | archive instead of delete |
| created_at, updated_at | INTEGER NOT NULL | |
Indexes: `name`, `phone`.

### invoices
| Column | Type | Rules |
|---|---|---|
| id | INTEGER PK | |
| invoice_number | TEXT NOT NULL UNIQUE | `YYYY-NNNN`, generated in the create transaction |
| customer_id | INTEGER NULL FK → customers.id | NULL = walk-in (সাধারণ ক্রেতা); `ON DELETE RESTRICT` |
| customer_name_snapshot | TEXT NOT NULL | name at time of sale |
| customer_phone_snapshot | TEXT NULL | |
| invoice_date | INTEGER NOT NULL | |
| subtotal_paisa | INTEGER NOT NULL | Σ line_total |
| discount_paisa | INTEGER NOT NULL | 0 ≤ discount ≤ subtotal |
| total_paisa | INTEGER NOT NULL | subtotal − discount |
| paid_paisa | INTEGER NOT NULL | 0 ≤ paid ≤ total; must equal total when walk-in |
| status | TEXT NOT NULL | `ACTIVE` or `CANCELLED` |
| cancelled_at | INTEGER NULL | |
| cancel_reason | TEXT NULL | |
| note | TEXT NULL | |
| created_at | INTEGER NOT NULL | |
Indexes: `invoice_number` (unique), `invoice_date`, `customer_id`, `status`.

### invoice_items
| Column | Type | Rules |
|---|---|---|
| id | INTEGER PK | |
| invoice_id | INTEGER NOT NULL FK → invoices.id | `ON DELETE RESTRICT` (invoices are never deleted) |
| product_id | INTEGER NULL | informational link only; no FK so product changes never affect history |
| product_name_snapshot | TEXT NOT NULL | |
| unit_snapshot | TEXT NOT NULL | |
| quantity | INTEGER NOT NULL | ≥ 1 |
| unit_price_paisa | INTEGER NOT NULL | sale price used on this invoice |
| unit_cost_paisa | INTEGER NOT NULL | product cost at time of sale |
| line_total_paisa | INTEGER NOT NULL | quantity × unit_price |
Indexes: `invoice_id`, `product_id`.

### customer_payments
| Column | Type | Rules |
|---|---|---|
| id | INTEGER PK | |
| customer_id | INTEGER NOT NULL FK → customers.id | `ON DELETE RESTRICT` |
| invoice_id | INTEGER NULL FK → invoices.id | optional: payment against a specific invoice; `ON DELETE RESTRICT`; must be an `ACTIVE` invoice of the same customer. If that invoice is cancelled later, the payment becomes void (rule 5). |
| amount_paisa | INTEGER NOT NULL | > 0 |
| paid_at | INTEGER NOT NULL | |
| note | TEXT NULL | |
| created_at | INTEGER NOT NULL | |
Indexes: `customer_id`, `invoice_id`, `paid_at`. (`invoice_id` was added in M2: Room needs an index on every foreign key column.)

### calculations
| Column | Type | Rules |
|---|---|---|
| id | INTEGER PK | |
| expression | TEXT NOT NULL | e.g. `12 × 35` |
| result_text | TEXT NOT NULL | e.g. `420` |
| created_at | INTEGER NOT NULL | |
Index: `created_at`. This is the only table the user may clear.

## 3.3 Business rules enforced in code
1. **Create invoice** (`InvoiceRepository.createInvoice`) inside `withTransaction`:
   validate lines → compute totals with `InvoiceCalculator` → generate next number for the year (`SELECT MAX` of the numeric sequence within the transaction, so `2026-10000` follows `2026-9999`; the year comes from the invoice date in the phone's time zone) → insert invoice → insert items. Any failure rolls back everything; a failed invoice does not use up a number.
2. **Cancel invoice**: inside `withTransaction`, only `ACTIVE` → `CANCELLED`, sets `cancelled_at` and reason. Items and payments untouched. Returns the amount to hand back: `paid_paisa` at the sale + Σ payments linked to that invoice (A3, A9).
3. **No deletes**: DAOs have no `@Delete` for invoices, items, customers, payments or products. Products and customers use `is_active`.
4. **Snapshots**: names, units, sale and cost prices are copied into `invoice_items`; customer name/phone into `invoices`. Reports and PDFs read only snapshot columns.
5. **Customer due** = Σ(total − paid) over the customer's `ACTIVE` invoices − Σ payments that still count (`CustomerDao.DUE_EXPRESSION`). A payment counts when it has no `invoice_id` or its invoice is `ACTIVE`; a payment linked to a cancelled invoice is **void** (A9). Void is derived from the invoice's status, not stored, so it cannot disagree with it; `PaymentDao.observeForCustomer` returns it as `is_voided`. A payment must be > 0 and cannot exceed the current due; a payment towards one invoice also cannot exceed what is left on that invoice (total − paid at the sale − earlier payments towards it, M4). The due is read and the payment written in one transaction. Cancelling an invoice can still leave the due below zero when earlier unlinked payments covered it; M4/M5 show that as money owed to the customer.
6. **Reports** consider only `ACTIVE` invoices. Profit = Σ (line_total − unit_cost × quantity) − discount (= total − cost, computed by `InvoiceCalculator`). Since M8 all totals for a period come from one query, `ReportDao.TOTALS_QUERY`, over `[from, to)` in epoch milliseconds (a period's days in the phone's time zone): invoice count, subtotal, discount, sales (Σ total), cost (Σ unit_cost × quantity from `invoice_items`), dues created (Σ total − paid), dues collected (Σ payments by `paid_at`, leaving out void payments, rule 5) and the number of cancelled invoices. It reads invoices through the `invoice_date` index (`+status` keeps SQLite from choosing the status index) and items through `invoice_id`. The home card মোট বাকি adds only customer dues above zero (`CustomerDao.observeTotalDue`). See A14.
7. Foreign keys are enabled (Room turns them on for databases with foreign keys) and checked in tests. All foreign keys use `RESTRICT` on delete and on update, so even raw SQL cannot remove a row that others point to.
8. **Where rules are enforced.** SQLite `CHECK` constraints are not used (Room entities cannot declare them). Amount, quantity and text rules are enforced by `InvoiceCalculator` and the repositories before every write; the DAOs are used only through repositories.
9. **SQL compatibility.** Android 8.0 ships SQLite 3.18, so queries avoid newer features (window functions, `UPSERT`, `RETURNING`, `IIF`). Robolectric tests run on the host's SQLite, not the phone's (risk R18).

## 3.4 Migration policy
- Every schema change: bump version, write `Migration(n, n+1)` in `data/db/Migrations.kt`, commit the exported schema JSON, add a `MigrationTestHelper` test.
- `fallbackToDestructiveMigration()` is forbidden.
- Backups record the DB version; restoring an older backup runs the same migrations.
