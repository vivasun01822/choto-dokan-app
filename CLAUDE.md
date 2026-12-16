# Choto Dokan: engineering rules

Read `docs/` before changing anything. Do not silently change decisions in `docs/02-architecture.md`.

- Work one milestone at a time (`docs/05-milestones.md`). Do not start the next one until the current one meets its acceptance criteria.
- Kotlin + XML Views + MVVM. No Compose, no Hilt, no backend, no network calls, no stock tracking, single user.
- Business logic lives in ViewModels, repositories and plain-Kotlin classes in `domain/`, never in Fragments or Views.
- Money is `Long` paisa. Never `Double`/`Float` for money.
- Invoice create and cancel run in one Room transaction. Invoices are never hard-deleted.
- Invoice items store snapshot name, unit, sale price and cost price. Never recompute old invoices from current product data.
- Product images are files in `filesDir/product_images/`, never BLOBs. Handle a missing file with a placeholder.
- Every schema change bumps the DB version and adds a `Migration` plus a migration test. Never use destructive migration.
- All user-facing text is Bengali, in `strings.xml`. Text >= 18sp, touch targets >= 56dp, every button has a text label.
- Add only dependencies listed in `docs/02-architecture.md` unless the decision is documented first.
- Write unit tests with every milestone and run them before committing.
