# CAP-14 — Integration & Scope Summary

Feature freeze effective **November 29, 2026**. Post-freeze changes are restricted to bug fixes on frozen scope and documentation updates. All financial integrations (banks, SMS OTP delivery, biller settlements, and merchant QR workflows) are **simulated**.

---

## Module Scope Matrix

| Ticket | Module / Capability | Status | Presentation Disposition |
| :--- | :--- | :--- | :--- |
| CAP-01 | Baseline reproducibility (IntelliJ build, GUI launch, JUnit suite, `--verify`) | Verified | **Included** |
| CAP-02 | SQLite wallet domain, `BigDecimal` money rules, ACID rollback, concurrency locks | Verified | **Included** |
| CAP-03 | Registration, salted SHA-256 auth, login lockout, `SessionManager` | Verified | **Included** |
| CAP-04 | Simulated SMS 2FA OTP, Transaction PIN, inactivity timeout | Verified | **Included** |
| CAP-05 | Dashboard shell, navigation back-stack, async `SwingWorker` loading | Verified | **Included** |
| CAP-06 | Peer-to-peer Send Money (preview, limits, fee policy, PIN, idempotency) | Verified | **Included** |
| CAP-07 | Cash In / Cash Out with simulated `MockBankAdapter`, timeout/settlement sync | Verified | **Included** |
| CAP-08 | Filtered transaction history, masked receipts, repeat drafts, post-commit notifications | Verified | **Included** |
| CAP-09 | Role-based Admin Controls, suspend/reactivate, traceable secret-free audit log | Verified | **Included** |
| CAP-10 | Pay Bills with seeded billers, masked biller refs, fee policy, notifications | Verified | **Included** |
| CAP-11 | Merchant QR PNG generation/import, validation, PIN payment, merchant terminal | Verified | **Included** |
| CAP-12 | Basic simulated loan workflow (`LoanPanel.form`, single product, admin approve/reject, single disbursement, full repayment) | Verified | **Included** (installments, partial repayment, penalties & advanced eligibility scoring deferred) |
| CAP-13 | Basic simulated investment workflow | Verified | **Included** |
| CAP-19..21 | Bound IntelliJ `.form` panels, `StatementFileService` file I/O, GoF design patterns & externalized config | Verified | **Included** |

---

## Seeded Demo Data & Biller References

Demo records are externalized in `config/otog.properties` and initialized idempotently via `DatabaseManager.initSchema()` and `DemoDataSeeder`.

### Seeded Accounts

| Role | User ID | Wallet ID | Name / Username | Mobile | Password | PIN | Initial Balance |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | ---: |
| `ADMIN` | `USR-ADMIN-01` | `WLT-ADMIN-01` | `admin` | `09000000000` | `password` | `123456` | `PHP 1,000.00` |
| `MERCHANT` | `USR-MERCHANT-01` | `WLT-MERCHANT-01` | `OTOG Merchant Store` | `09178888888` | `Merchant123!` | `8888` | `PHP 0.00` |
| `USER` | `USR-DEMO-01` | `WLT-DEMO-01` | `Demo Sender` | `09000000101` | `DemoPass123!` | `1234` | `PHP 5,000.00` |
| `USER` | `USR-DEMO-02` | `WLT-DEMO-02` | `Demo Recipient` | `09000000102` | `DemoPass123!` | `5678` | `PHP 1,500.00` |

### Seeded Demo Banks & Cash Channels
- **Linked Bank Accounts** (seeded per account): `BDO Unibank` (`•••• 1234`, Default), `Bank of the Philippine Islands (BPI)` (`•••• 5678`), `Metrobank` (`•••• 9012`).
- **Cash Channels**: `GCash`, `Maya`, `BDO`, `BPI`, `7-Eleven OTC`.

### Seeded Demo Billers & Sample References
| Biller | Sample Account Reference | Sample Amount |
| :--- | :--- | ---: |
| `Meralco (Electricity)` | `MERALCO-10023456` | `PHP 1,250.00` |
| `Manila Water (Water)` | `MWATER-20034567` | `PHP 485.50` |
| `Maynilad (Water)` | `MAYNILAD-30045678` | `PHP 520.00` |
| `PLDT (Telecom & Internet)` | `PLDT-40056789` | `PHP 1,699.00` |
| `Globe Telecom (Mobile & Broadband)` | `GLOBE-50067890` | `PHP 999.00` |

---

## Verification & Run Configurations

Run shared configurations in IntelliJ IDEA from the repository root (`Build → Build Project`, **OTOG E-Wallet**, **OTOG All Tests**):

| Configuration | Argument | Purpose |
| :--- | :--- | :--- |
| **OTOG Verify** | `--verify` | Headless startup check and SQLite schema initialization |
| **OTOG Seed Demo** | `--seed-demo` | Seed demo data and print the account, biller, and bank summary |
| **OTOG Reset Demo** | `--reset-demo` | Replace the configured database (`data/otog.db`) with a fresh demo baseline |

### End-to-End Transfer Verification Sequence
1. **Sign In & 2FA**: Sign in as `Demo Sender` (`09000000101` / `DemoPass123!`) and enter the simulated SMS 2FA OTP.
2. **Validation**: Invalid, over-limit, insufficient-fund, or wrong-PIN attempts reject with zero balance, ledger, or notification mutations.
3. **Transfer**: Send funds to `Demo Recipient` (`09000000102`), confirm preview, and authorize with PIN `1234`.
4. **Atomic Ledger Commit**: Sender debited (`amount + fee`), recipient credited (`amount`), `COMPLETED` transaction and `DEBIT`/`CREDIT` ledger rows committed together.
5. **Post-Commit Notifications**: Persistent `TRANSFER_SENT` and `TRANSFER_RECEIVED` notifications recorded with masked identifiers.
