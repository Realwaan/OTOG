# OTOG capstone live demo

**Monday, December 7, 2026 · 8 minutes**

Follow one payment from the store's QR request to the customer's wallet and back to the store's sales record. The team can split the demo into opening and merchant, customer, then merchant verification and closing. Keep one person at the keyboard.

## Before presenting

- In IntelliJ, select **OTOG E-Wallet → Edit Configurations**. Keep the existing VM option and add `-Dotog.db.path=data/otog-capstone-live.db`. Use a fresh filename for the presentation and a different filename for rehearsal. OTOG seeds a fresh database on first launch.
- Open the login screen before handing over to the presenter. Check that the projector shows both the app and its dialogs. Create a folder for the QR PNG and statement. Use a fresh QR filename on stage.
- Keep the demo sign-ins off the projected slide. Read the simulated SMS code from the app dialog at each login. Keep a rehearsal PNG and a screenshot of its merchant receipt available if time runs short.

| Account | Mobile | Password | Transaction PIN | Starting balance |
| --- | --- | --- | --- | ---: |
| OTOG Merchant Store | `09178888888` | `Merchant123!` | `8888` | PHP 0.00 |
| Demo Sender | `09000000101` | `DemoPass123!` | `1234` | PHP 5,000.00 |
| Demo Recipient | `09000000102` | `DemoPass123!` | `5678` | PHP 1,500.00 |

## Stage cues

| Time | What to do | What to say or show |
| --- | --- | --- |
| 0:00–0:35 | Introduce OTOG on the login screen. | “We’ll use OTOG to pay a store and verify the sale from both accounts. This capstone uses simulated accounts, banking, and SMS.” |
| 0:35–1:50 | Sign in as **OTOG Merchant Store**. Go to **Merchant QR → Merchant Terminal & Sales**. Enter `125.00` and note `Capstone order`. Click **Generate Merchant QR**, then **Export / Save QR Image…**. Save `capstone-order.png` and log out. | “The merchant fixes the amount at PHP 125. The customer will import this PNG in OTOG.” Show the generated QR briefly. |
| 1:50–3:00 | Sign in as **Demo Sender**. Open **Cash In / Out** and choose `CASH_IN`, the default **BDO** bank, and mock provider mode `SUCCESS`. Enter `500.00`, submit, and confirm. | “The simulated bank confirms the deposit.” Show the balance rising from **PHP 5,000.00** to **PHP 5,500.00**. |
| 3:00–4:05 | Open **Send Money**. Enter Demo Recipient's mobile `09000000102`, amount `300.00`, and the sender PIN. Submit, show the recipient preview, then confirm. | “We verify the recipient and total before authorizing the transfer.” Show the sender at **PHP 5,200.00**. The recipient balance becomes **PHP 1,800.00**. |
| 4:05–5:30 | Open **Merchant QR → Pay Merchant (QR Import)**. Import `capstone-order.png`. Show the merchant and fixed amount, enter the sender PIN, click **Confirm & Pay**, and accept the confirmation. Import the same PNG again if time allows. | “OTOG verifies the merchant and amount before moving funds. The same payment request can only succeed once.” Show success, **PHP 5,075.00** in the sender wallet, and the reuse error if demonstrated. |
| 5:30–6:40 | In **Overview**, select the transaction labeled **Capstone order** or match the QR payment reference. Open its receipt and point out the reference and masked details. Log out. | “The customer has a receipt that can be matched to the merchant's sale.” If time permits, export a CSV statement. |
| 6:40–8:00 | Sign back in as **OTOG Merchant Store**. Open **Merchant QR → Merchant Terminal & Sales**. Click **Refresh Sales**, select the PHP 125.00 row, and click **View Merchant Receipt**. | Show the matching sale and the merchant balance rising to **PHP 125.00**. “Both accounts can verify the same payment, and the debit and credit settle together.” |

## If the slot is shorter

Run the QR payment and merchant verification only. Generate a fresh PHP 125.00 QR in the presentation database before your slot, start as **Demo Sender**, import and pay, show the receipt, then sign in as the merchant to show the sale. With a fresh database and no cash-in or transfer, the sender finishes at **PHP 4,875.00**.

If a dialog is hidden, bring the app forward before clicking again. If a QR is already paid, use a fresh QR for a new sale. If the live app cannot continue, show the rehearsed receipt and sales screenshot and identify them as rehearsal evidence.
