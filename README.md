# OTOG E-Wallet

One Team One Goal (OTOG) is a Java Swing desktop wallet built for **CSIT227 — Object-Oriented Programming**. Customers can send pesos, pay bills and pay a merchant by importing a QR image. Each account can review its side of a payment after signing back in. SQLite stores the wallet records locally. Banking, SMS, loans and investments are simulated.

## Run the application

1. Open the repository root in IntelliJ IDEA with the Swing UI Designer plugin enabled.
2. Set the project SDK to JDK 19 or later. The repository includes the SQLite driver, Swing form runtime and JUnit in [lib/](lib/).
3. Select **OTOG E-Wallet** and click **Run**. IntelliJ compiles the bound Swing forms and opens the login window. On first launch, OTOG creates `data/otog.db` and seeds the accounts below.
4. Sign in with a mobile number and password, then enter the code shown in the simulated SMS dialog. Use the account’s transaction PIN when authorizing payments.

### Demo accounts

| Account | Mobile | Password | Transaction PIN | Opening balance |
| --- | --- | --- | --- | ---: |
| Demo Sender | `09000000101` | `DemoPass123!` | `1234` | PHP 5,000.00 |
| Demo Recipient | `09000000102` | `DemoPass123!` | `5678` | PHP 1,500.00 |
| OTOG Merchant Store | `09178888888` | `Merchant123!` | `8888` | PHP 0.00 |
| Administrator | `09000000000` | `password` | `123456` | PHP 1,000.00 |

### Try a transfer

On a fresh database, sign in as **Demo Sender**. Open **Send Money**, enter the recipient’s mobile number `09000000102`, enter `100.00` and the sender’s PIN, then submit. Check the recipient and total in the preview before confirming. With the default fee settings, the sender now has **PHP 4,900.00**. Sign in as **Demo Recipient** to see **PHP 1,600.00** and the incoming transfer in **Overview**.

For the eight-minute presentation, start with a separate fresh database. The walkthrough follows a merchant’s QR request through payment, customer receipt and merchant sales history. [Capstone live demo](docs/CAPSTONE-LIVE-DEMO.md)

## What to explore

| Area | What you can verify |
| --- | --- |
| Account access | Register a user, sign in with a one-time code, and manage a transaction PIN. Failed attempts and session inactivity trigger access controls. |
| Cash In / Out | Select a linked demo bank and simulate a successful, pending or failed operation. Check the transaction status and resulting balance. |
| Send Money and Pay Bills | Preview a transfer or utility payment, check the recipient or biller and authorize with a PIN. Currency inputs reject excess decimal places. |
| Merchant QR | Generate a fixed- or open-amount OTOG QR PNG as a merchant. Import it as a customer and match the receipt to the merchant’s sales record. |
| Loans and investments | Apply for a simulated loan, review it as an administrator and repay an approved loan in full. Buy or redeem units in the simulated investment fund. |
| History and files | Filter transactions, inspect masked receipts and prepare a repeat draft. Export statements in text or CSV, reload them for inspection and check their integrity. Existing export files prompt for overwrite confirmation in the UI. |
| Administration | Inspect accounts and wallets, manage roles, suspend or reactivate an account and review the administrative audit log. |

## Object-oriented design

A transfer starts in a Swing panel. The wallet service checks ownership and funds, then uses SQLite repositories to commit balance changes, the transaction and its ledger entries together. The same transaction can later be loaded to display a receipt.

| Concept | Example in the project |
| --- | --- |
| Encapsulation | The [Wallet](src/com/otog/model/Wallet.java) model exposes debit and credit operations for balance changes. |
| Abstraction | [WalletOperations](src/com/otog/service/WalletOperations.java) defines the service calls available to wallet clients. A protection proxy checks access before forwarding calls. |
| Inheritance and polymorphism | Transfers, bill payments, loans and investments extend [Transaction](src/com/otog/model/Transaction.java). Each subtype supplies its own receipt details and draft-copy behavior. |
| Bridge | Statements and receipts use a [DocumentFormat](src/com/otog/service/DocumentFormat.java) implementation to write pipe-delimited text or CSV. |

<details>
<summary>Design patterns to trace in the code</summary>

| Pattern | Example | Role in the wallet |
| --- | --- | --- |
| Singleton | `SessionManager` | Shares the active session across screens. |
| Factory Method | `TransactionFactory` | Restores the transaction subtype associated with a stored type. |
| Abstract Factory | `PaymentProviderFactory` | Supplies related bank and fee components for simulated payments. |
| Builder | `ReceiptBuilder` | Assembles receipt details for the viewer. |
| Prototype | `Transaction.copyAsDraft` | Creates a new draft from a previous transaction. |
| Adapter | `MockBankAdapter` | Exposes simulated banking through the wallet’s bank interface. |
| Bridge | `ExportableDocument` and `DocumentFormat` | Lets the same document use different output formats. |
| Composite | `CompositeFeePolicy` | Combines flat and percentage fees in one calculation. |
| Decorator | `ValidatingBankAdapterDecorator` | Adds validation around a bank adapter. |
| Facade | `WalletService` | Coordinates repository updates behind wallet operations. |
| Flyweight | `UiTheme` | Shares fonts and colors across Swing screens. |
| Protection Proxy | `ProtectedAdminServiceProxy` | Checks access before forwarding administrative requests. |

</details>

[View the full UML class diagram](Class%20Diagram/ewallet_cd.png) · [Open the editable diagrams.net source](Class%20Diagram/ewallet_cd.drawio)

## Verification and demo data

Run these shared configurations in IntelliJ from the repository root.

| Configuration | Purpose |
| --- | --- |
| **OTOG Verify** | Check application startup and initialize the SQLite schema without opening a window. |
| **OTOG All Tests** | Run the JUnit suite, including transaction rollback, permissions, file handling and cross-feature workflows. |
| **OTOG Seed Demo** | Seed the configured demo records and print a summary. |
| **OTOG Reset Demo** | **Replaces the configured database** with a fresh demo baseline. Use this on a disposable demo database. |

To keep a rehearsal separate, add `-Dotog.db.path=data/rehearsal.db` to the **VM options** of each configuration that should use it. Demo accounts, fees, limits and timeouts are defined in [otog.properties](config/otog.properties). The [integration guide](docs/CAP-14-FEATURE-FREEZE.md) includes the feature matrix, sample biller references and verification scenarios.

## Team

| Member | Project responsibility |
| --- | --- |
| Marc Andrei Regulacion | Baseline and domain model |
| Jeremy Navarro | Authentication, login UI and bill payments |
| Kyle Nino Duran | Core transaction UI |
| Matthew Dela Cruz | Admin controls, loans and investments |
| Al Francis Egtic | Security, QA and documentation |
