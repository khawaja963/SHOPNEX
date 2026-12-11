# SHOPNEX – Smart Business Management

Android Native project foundation (Kotlin + Jetpack Compose).

## Source implemented so far
- Official SHOPNEX artwork is bundled as `app/src/main/res/drawable-nodpi/shopnex_logo.webp` and launcher icon density assets.
- Navy Blue + Silver Compose starter theme is present.
- English/Urdu runtime language selector is implemented, the selection is persisted on-device, and Urdu mode applies RTL layout direction across Compose screens.
- Room local database entities and DAOs exist for products, customers, suppliers, expenses, sales, sale items, purchases, purchase items, and shop profile.
- `ShopnexRepository` provides offline local CRUD write paths for products, customers, suppliers, expenses, and shop profile.
- Sale creation saves invoice header and line items in one database transaction, validates quantities/discount/payment, and decreases stock atomically.
- Purchase creation saves purchase header and line items in one database transaction and increases stock atomically.
- Cancelling a sale restores its product quantities atomically and avoids restoring stock twice.
- Barcode/QR lookup query excludes soft-deleted products.

## Not implemented / not verified yet
This is not a complete business application. Full login and recovery, remaining business workflows, final language QA, thermal printer hardware validation, and full test coverage remain outstanding. Google Drive source integration is present but requires owner OAuth setup and real-device validation.

## Build
Open this folder in Android Studio with Android SDK 35 and JDK 17 configured. The project currently does not include a Gradle wrapper. Build and device testing have not yet been verified in this environment; no APK build is claimed.

## Stage update: Products, contacts, and inventory UI

Implemented in this source revision:
- Product create, list, edit, and soft-delete screens backed by Room through `ShopnexRepository`.
- Customer and supplier create/list/edit screens backed by Room.
- Inventory screen with stock increase/decrease actions and a guard against negative stock.
- The app opens these business modules after successful local owner authentication.

Validation status:
- Source files and ZIP archive can be inspected locally.
- Android Gradle build and device/emulator tests have NOT been run in this environment because Gradle/Android SDK are not installed here. Do not treat this as a verified APK or a fully completed SHOPNEX app.

## Stage: Sales, Purchase and Expense workflows (source implementation)
- Added Sales, Purchase and Expense tabs to the Compose business workspace.
- Sales and Purchase screens select an existing product, accept quantity/unit price/party label/overall discount/paid amount, and persist through the offline-first repository.
- Sales creation uses the repository transaction to write invoice header + line item and decrement stock atomically; insufficient stock and invalid totals are rejected.
- Purchase creation writes purchase header + line item and increments stock atomically.
- Expense screen writes dated expense records to Room and observes the local expense list.
- The screens observe Room Flows, so saved records update in the UI while offline.

Verification note: source edits and ZIP integrity were checked in this environment. Android compilation/device testing was not run because a Gradle executable/wrapper and Android SDK are not available here. These workflows are a first-pass single-line transaction UI, not the final multi-item invoice editor or finished customer/supplier picker.

## Stage: Multi-item invoice composer (source implementation)
- Replaced the one-product Sales entry form with a multi-line invoice composer.
- Supports adding multiple existing products to one invoice, combining repeated product selections, editing quantity/unit price per line, and deleting individual lines before save.
- Captures invoice number, customer name/mobile, overall discount, paid amount, and shows subtotal, grand total, and remaining balance previews.
- Persists all lines through the existing repository transaction; repository validates amounts and stock and saves header + lines atomically while decrementing stock.
- Invoice item editor is English-only, consistent with the approved invoice language requirement.

Verification: source integration and archive creation were checked. Android compilation and device testing were not run because Gradle/Android SDK are not available in this environment. PDF generation/sharing, invoice history/detail view, shop profile data on invoice, and thermal printing remain outstanding parts of the invoice milestone.


## Invoice completion stage (source implementation)
- Added persistent invoice retrieval (saved header + saved line items) and invoice history in Sales.
- Added A4 PDF generation from saved invoice data with pagination (18 line items per A4 page), invoice number/date/customer, item table, one overall discount, grand total, paid amount, and balance.
- Added Android FileProvider-based PDF sharing through the system share sheet.
- Added separately reflowed 58mm and 80mm receipt PDF layouts; these are not scaled A4 pages. They can be sent to a compatible print app.
- Added Shop Profile / Invoice Settings for shop name, address, mobile and visibility toggles.
- Added selection of a saved customer when composing a sale invoice.
- Remaining invoice work: shop logo image picker/rendering; direct Bluetooth thermal-printer discovery/connection and device-specific command handling; Android PrintService/physical printer validation; full UI/device QA. A receipt PDF share is not equivalent to verified direct Bluetooth printing.
- Verification status: source edits and ZIP integrity only. Android Gradle build and real-device/physical-printer tests were not possible in this environment (no Gradle executable/Android SDK configured).


## Stage: Barcode / QR scanning in Sales invoice
- Added ZXing camera scanner dependency and a barcode/QR scan action directly inside the multi-item Sales invoice composer.
- Scanned codes are looked up against the local Room product database (offline); matching products are added to the current invoice automatically, and repeated scans increment quantity.
- Unknown codes show a Product Not Found message. A clear beep is played after a matching product is successfully added.
- Added a camera hardware feature declaration without requiring every device to have a camera at install time.
- Shop Profile now defaults to the confirmed shop name: Bella Cosmetics & Gift Center, and the initial profile record is created locally if none exists.

Verification: source integration and ZIP integrity only. Android Gradle build, camera permission flow, scanner operation, and physical device beep have NOT been tested in this environment.


## Stage: Offline report center (initial implementation)
- Added a More / Reports section with Today (date-wise), current month, current year, and custom from/to date range filters.
- Report summaries read directly from Room and work offline: sales totals/received/receivables, purchase totals/paid/payables, expenses, current stock quantity, and product/customer/supplier counts.
- Added CSV (Excel-compatible) and A4 PDF summary export using Android share sheet.
- Returns and full Profit & Loss are explicitly not calculated yet because dedicated returns records and sale-time cost-of-goods data are not yet represented in the database; no misleading totals are shown.

Verification: source integration and ZIP integrity only; Android compilation and device testing have not been run.


## Latest development stage — payment ledger and profit reporting
- Added a Room migration from database version 1 to 2. Existing sale items gain a purchase-cost snapshot column; a party-payments ledger table is added.
- New sales save the product purchase cost at sale time, so gross profit reporting does not change when a product's current purchase price is edited later.
- Added customer invoice receipt and supplier payment operations. Each operation writes a ledger record and updates the invoice/purchase outstanding balance atomically.
- Added a Payments / Ledger screen for receiving customer balances and recording supplier payments.
- Expanded offline reports with cost of goods sold, gross profit before expenses, customer receipts, supplier payments, and an operating result after recorded expenses.
- Historical sale rows created before this migration have a zero cost snapshot; their historical gross profit is therefore incomplete until costs are corrected. Sales/purchase returns are not yet implemented and are excluded from profit calculations.
- OTP delivery/recovery, translation coverage for remaining dynamic/error strings and RTL visual verification, and real Bluetooth printer testing remain outstanding. Google Drive sign-in still requires owner OAuth credentials and device signing fingerprints. Google Drive OAuth and OTP require external project credentials/delivery configuration; no fake in-app-only integration is claimed.
- Verification in this environment: source files updated; Android build and device tests not run because Android SDK/Gradle are not available here.

## Latest stage — returns and return-aware reporting (source implementation)
- Added Room version 3 migration and persistent records for sales returns, purchase returns, and return line items.
- Added a Sales / Purchase Returns screen. It selects the original invoice or purchase and an original line item, accepts a return quantity and optional reason, and prevents returning more than the original sold/purchased quantity across multiple return events.
- Sales returns restore stock; purchase returns remove stock. Both operations and return records are written atomically.
- Return values allocate the original transaction-level discount proportionally across the returned line value.
- Outstanding customer/supplier balances are reduced by the return amount, down to zero. Any excess value beyond the open balance is not automatically refunded/credited and must be settled separately.
- Reports now show sales returns and purchase returns; net sales, net purchases, returned cost, and gross profit reflect recorded sales returns.
- Return records are stored offline in the local Room database.

## Remaining before a production-ready release
- Android compilation, Room schema validation, and full emulator/real-device testing. This environment has no Android SDK or Gradle executable/wrapper, so no APK can be built here yet.
- Google Drive backup/restore source integration is present; owner OAuth setup and real-device verification are still required. Backups use HTTPS and Google Drive appDataFolder storage; client-side archive encryption is not implemented.
- Password recovery by email/SMS OTP. This needs a secure backend and configured email/SMS delivery provider; the local password login is not an OTP recovery system.
- Run a full on-device language QA pass and finish any remaining dynamic/error-message translations; Urdu/English selector and RTL layout direction are implemented.
- XLSX export (CSV and PDF exports exist; CSV opens in spreadsheet apps but is not an XLSX workbook).
- Direct Bluetooth thermal printer discovery/printing and physical 58mm/80mm printer testing. Receipt PDF generation exists but is not equivalent to direct printer integration.
- Shop logo picker and invoice logo rendering; app icon switching; final dashboard design/theme settings; customer purchase history/ledger; password recovery flow.
- Sales return excess refund/customer credit and supplier excess credit/refund settlement workflows.

No build or device-test success is claimed in this source stage.

## Google Drive backup integration (source implementation)
- Added Google sign-in flow requesting the restricted `drive.appdata` scope.
- Added Drive API v3 transport for creating ZIP backups in the app-private `appDataFolder`, listing backups, downloading and integrity-checking a restore archive.
- Added a Google Drive Backup tab with Connect, Back Up Now, Find Backups and Restore actions.
- Backup archive contains the Room database, language/theme/launcher-icon preferences, invoice logo, and metadata. It excludes Google credentials and the local owner-password DataStore. Restore is performed with Room closed; after restore, force-stop SHOPNEX and reopen it so Room opens the restored database.

### Required Google Cloud setup before sign-in can work
1. Create/select a project in Google Cloud Console and enable Google Drive API.
2. Configure OAuth consent screen (testing users must include the owner's Gmail account).
3. Create an OAuth **Web application** client ID and place it in `app/src/main/res/values/google_auth.xml` as `google_web_client_id`.
4. Create an OAuth **Android** client for package `com.shopnex.app`; register the debug/release SHA-1 and SHA-256 signing certificate fingerprints.
5. Install Google Play services on the Android phone and test sign-in, backup, listing and restore.

The repository does not contain the owner's Google Cloud project/client ID or signing fingerprints. Until those are configured, Google sign-in will intentionally show an OAuth setup message. Automatic scheduled backup/retry is implemented with WorkManager. See `GOOGLE_DRIVE_SETUP.md` for the owner configuration and phone verification checklist. Never commit OAuth secrets or access tokens to source control.

## Automatic Google Drive backup scheduling (added)
- After the owner completes Google sign-in and grants the `drive.appdata` scope, SHOPNEX queues an immediate backup constrained to an available network and schedules a periodic backup approximately every 24 hours.
- WorkManager retries transient failures with backoff. Android may defer the exact run time because of battery and background execution policies.
- The worker reuses the previously signed-in Google account; it does not ask for or store a password. The owner can still run a manual backup from the Backup screen.
- The app records the timestamp of the last successful automatic upload locally.

## Required owner OAuth configuration (cannot be fabricated in source)
1. In Google Cloud Console create/select a project and enable **Google Drive API**.
2. Configure the OAuth consent screen and add the owner's Gmail as a test user while the app is in testing.
3. Create a **Web application** OAuth client ID. Put that ID in `app/src/main/res/values/google_auth.xml` under `google_web_client_id` (replace the placeholder).
4. Create an **Android** OAuth client for package `com.shopnex.app`, using the SHA-1/SHA-256 fingerprint of the certificate that signs the installed APK. Debug and release signatures are different; register the one used for each build.
5. Rebuild, install, connect the account, and approve Drive app-data access. Verify an upload appears in the Backup screen and that the worker succeeds while the phone has internet.

The repository deliberately contains no owner's client ID, signing key, refresh token, or Google credentials. Those are project/account-specific and must be supplied/configured by the app owner. Never send passwords or private signing keys in chat.

## Additional report export — XLSX source implementation
- Added a native minimal OpenXML `.xlsx` workbook exporter for the currently selected report range.
- The Excel export includes the same report metrics as CSV/PDF and shares through Android's system share sheet.
- No extra spreadsheet runtime dependency is required; the workbook package is assembled with the JDK ZIP APIs.
- Android compilation and opening the generated workbook in Excel/Sheets have not yet been verified in this environment.

## Latest coding pass — approved remaining workflows

Implemented in this source update:
- Added a mobile-first Business Dashboard as the initial screen, with today's sales/purchases/expenses, stock/customer/invoice summaries, receivables/payables, and quick navigation actions.
- Added customer purchase history: selecting a customer opens their chronological saved invoices, purchased line items, invoice totals, paid amounts, and outstanding balances.
- Added shop logo selection from the phone's image picker. The selected image is copied into app-private storage, can be shown/hidden on invoices, and is rendered in A4 and receipt PDF output.
- Completed return settlement bookkeeping: sales returns first reduce the invoice's open balance and record any excess as a customer refund/credit due; purchase returns reduce supplier payables and record excess as supplier credit due.

Still not complete or verified:
- Urdu/English selector and RTL direction are implemented; full on-device QA and residual message translation still need verification.
- Password recovery by email/SMS OTP requires an owner-configured secure backend and delivery provider.
- Direct Bluetooth thermal-printer discovery/printing requires Android Bluetooth permissions, printer protocol integration, and physical printer testing. Current 58mm/80mm receipt PDFs are shareable layouts, not direct Bluetooth printing.
- User-selectable dashboard themes and launcher icon variants need the remaining settings/assets integration.
- Google Drive source integration is now present; it cannot connect until owner OAuth credentials and signing fingerprints are configured. No live backup/restore test is claimed.
- Commercial activation/licensing server and admin panel are not included in this Android source package.
- Android compilation, Room schema validation, emulator/phone QA, camera scan/beep testing, PDF rendering, and XLSX opening have not been run here. This environment has no configured Android SDK or Gradle executable/wrapper; do not treat this ZIP as a verified APK.

## Latest invoice printing addition — direct Bluetooth source integration
- Added direct ESC/POS output to already-paired classic Bluetooth SPP thermal printers.
- Sales invoice history now offers separate direct-print actions for 58mm and 80mm paper; the owner chooses a paired printer and confirms the invoice before sending.
- Added Android 12+ `BLUETOOTH_CONNECT` runtime permission handling and legacy Bluetooth permissions for older Android versions.
- This is source-level printer integration only. Printer models vary in SPP support, character sets, paper width, cutter behavior, and ESC/POS dialect; successful physical output, alignment, and cutting must still be verified on the owner's actual 58mm and 80mm printers. BLE-only printers are not supported by this SPP implementation.


## Dashboard update (December 2026)
The dashboard source has been expanded to follow the approved reference layout and SHOPNEX navy-blue/silver palette. It now includes the shop identity/logo area, searchable products/customers/invoices, notification/reminder panel, live daily sales/returns/purchases/expenses and stock/customer/supplier/invoice statistics, icon-based quick actions, a seven-day sales bar overview, featured stock products, a weekly sales activity calendar, and valuable customers ranked by recorded purchases. A responsive slide-out left navigation drawer now includes matching icons for every main section. Dashboard figures are read from the local Room-backed data streams.

This source update has not been compiled or tested on an Android device in this environment; do not treat it as a verified APK build.


## Bilingual UI update (2026-12-10)
- Added a persistent English/Urdu selector on the login screen and main app header.
- Saved language preference locally so it remains selected after app restart.
- Urdu mode applies RTL layout direction throughout Compose UI.
- Main navigation, dashboard, invoice-entry controls, reports, customer/stock/payment screens and common status messages now use a shared translation layer.
- Invoice/PDF document output remains English.
- Android build and real-device RTL verification are still required; dynamic backend/exception messages may need additional translation coverage.


## App icon customization
- Settings / navigation includes **Change App Icon**.
- Four bundled launcher variants are available: Navy Blue, Emerald Green, Burgundy, and Charcoal Silver.
- Android `activity-alias` launcher entries are switched through `PackageManager`; the selection is saved locally.
- All variants use the bundled SHOPNEX logo with different adaptive-icon background colors. A completely new uploaded logo/design must be bundled in a new APK; Android does not support arbitrary launcher-image replacement from an image picker.
- Launcher refresh behavior can vary by device/launcher and still needs physical-device verification.


## Password recovery client (email / phone OTP)
- Added a login-screen **Forgot password? Recover by email or phone** flow in both UI languages.
- The owner chooses Gmail/email or mobile, requests an OTP, enters the code, and sets a new local owner password after the server confirms the OTP.
- The app calls HTTPS endpoints `/v1/auth/recovery/request` and `/v1/auth/recovery/verify`; OTP generation, expiry, rate limiting, contact ownership checks, and email/SMS delivery are server responsibilities.
- The recovery API base URL is a placeholder in `app/src/main/res/values/strings.xml`; replace it with the deployed HTTPS server. The current project has no configured owner contacts or mail/SMS provider credentials, so live delivery is NOT active yet.
- See `PASSWORD_RECOVERY_BACKEND.md` for the exact API contract and security requirements.
- Recovery UI and client source are added; Android compilation and end-to-end email/SMS tests remain unverified.
