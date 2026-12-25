# 💰 Wealth Management & Portfolio Tracker

<p align="left">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.2.10-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white"/>
  <img alt="Jetpack Compose" src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white"/>
  <img alt="Room Database" src="https://img.shields.io/badge/Room%20SQLite-v8%20%2B%20KSP-0F9D58?style=for-the-badge&logo=sqlite&logoColor=white"/>
  <img alt="Android SDK" src="https://img.shields.io/badge/Android-API%2024%20➔%2036-3DDC84?style=for-the-badge&logo=android&logoColor=white"/>
  <img alt="Testing" src="https://img.shields.io/badge/Tests-JUnit%20%7C%20Robolectric%20%7C%20Roborazzi-F59E0B?style=for-the-badge"/>
</p>

An **offline-first, privacy-centric Android Personal Finance & Wealth Management Application** built in **100% Kotlin** and **Jetpack Compose (Material 3)**.

Designed for complete financial clarity without compromising data ownership, the app unifies multi-asset portfolio tracking (**27+ pre-configured categories** including Equities, Mutual Funds, FDs/RDs, Gold, Real Estate, Crypto, Retirement, Money Lent, and **Digital Property**), monthly snapshot valuations with automatic gap-filling, true **XIRR & TWRR** analytics, recurring cash flows, liabilities & insurance vaults, on-device password-protected **Credit Card PDF Statement parsing**, **37+ interactive financial calculators**, and a full **15-domain JSON backup/restore** engine.

---

## 📱 Demo Screenshots

> UI mockups illustrating the Material 3 Royal Blue & Indigo design system (`#F8FAFC` high-density canvas, custom Canvas charts, auto-filled month review banners, and high-density financial cards).

| Executive Portfolio Dashboard | Monthly Snapshot Entry | Reports & Analytics | Cards & 37+ Calculators |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/dashboard_overview.jpg" alt="Executive Portfolio Dashboard" width="210"/> | <img src="docs/screenshots/monthly_entry.jpg" alt="Monthly Snapshot Entry" width="210"/> | <img src="docs/screenshots/reports_analytics.jpg" alt="Reports & Insights" width="210"/> | <img src="docs/screenshots/cards_calculators.jpg" alt="Credit Cards & Financial Calculators" width="210"/> |
| *Royal Blue/Indigo hero net worth card, timeframe filters (`1M`–`All`), goal progress bar, custom Canvas trajectory & allocation charts.* | *Auto-forward-filled current month with `AUTO-COPIED` badge & unreviewed notice banner, inline math input (`125000+15000`), and 1-tap SIP/EMI apply.* | *Segmented analytics tabs (`Wealth`, `Cash Flow & Lent`, `FIRE & Tax`), Period A vs. B waterfall, XIRR, Savings Rate, DSR, and Emergency Runway.* | *Credit card utilization & PDF parser alongside categorized FIRE, Step-Up SIP, XIRR, Income Tax, Loan EMI, and Govt. Scheme calculators.* |

---

## 🧠 Engineering & Architecture Highlights (Technical Overview)

This project was engineered to handle real-world personal finance accounting edge cases cleanly rather than acting as a simple CRUD wrapper:

### 1. Clean Architecture + Unidirectional Data Flow (MVVM)
```text
┌──────────────────────────────────────────────────────────────────────────┐
│ UI Layer (Jetpack Compose + Material 3 + Lifecycle-Aware StateFlow)      │
│ • Screens observe immutable UiState via collectAsStateWithLifecycle()     │
│ • ViewModels combine multi-table reactive Flows & dispatch domain intents│
└───────────────────────────────────┬──────────────────────────────────────┘
                                    ▼
┌──────────────────────────────────────────────────────────────────────────┐
│ Domain Layer (Pure Kotlin Financial & Analytics Engines)                 │
│ • UnifiedFinancialEngine — Net worth invariants, EMI split, TWRR, cash   │
│ • ReportingAnalyticsEngine — Multi-period diffs, DSR, emergency runway   │
│ • XirrEngine — Numerical Newton-Raphson / bisection solver for XIRR (%)  │
│ • FinanceCalculators & LoanCalculators — 37+ deterministic formulas      │
└───────────────────────────────────┬──────────────────────────────────────┘
                                    ▼
┌──────────────────────────────────────────────────────────────────────────┐
│ Data Layer (Room SQLite v8 + KSP + Repositories + File/PDF Utilities)    │
│ • AppDatabase (13 Entities, 6 DAOs, Non-destructive SQLite Migrations)   │
│ • Repositories coordinate Room flows, SIP/RD sync, & Master JSON Backup  │
└──────────────────────────────────────────────────────────────────────────┘
```

### 2. Strict Financial Accounting Invariants (`UnifiedFinancialEngine`)
- **True Net Worth Isolation**: Computes `True Net Worth = Total Assets − Total Liabilities (Active Loans + Unpaid Credit Card Dues)`. Insurance sum assured, unused credit limits, and uncollected future interest on money lent **never inflate asset totals or net worth**.
- **Organic Return vs. Capital Flows**: Separates genuine market appreciation from fresh capital `Contributions` and `Withdrawals`. Internal asset transfers (`TransferAssetDialog`, e.g., Bank ➔ Mutual Fund) maintain a **0.0 net-worth delta**.
- **Loan Amortization Split**: Automatically decomposes each monthly loan EMI into **Principal Repayment** (reduces balance-sheet liability) and **Interest Cost** (categorized as monthly cash-flow expense).
- **Dual Return Metrics**: Evaluates both **Money-Weighted Return (XIRR)** via iterative root-finding (`XirrEngine`) across irregular cash flows and **Time-Weighted Return (TWRR)**, alongside inflation-adjusted real returns.

### 3. Seamless Monthly Timeline & Auto-Forward Fill
- **Current Month Defaulting**: Dashboard, Monthly Entry, Expenses, and Reports automatically anchor to the active calendar month (`YYYY-MM`).
- **Zero-Gap History (`ensureSnapshotsUpToCurrentMonth`)**: If the user skips opening the app for 2–3 months, the repository sequentially generates each missing month up to today by carrying forward prior asset valuations.
- **Verification State (`isReviewed` Flag)**: Auto-generated snapshots are persisted with `isReviewed = false` (added via Room `MIGRATION_7_8`), displaying an **`Auto-copied • Unreviewed`** indicator pill and warning banner across Dashboard and Monthly Entry until the user explicitly confirms and saves the snapshot.

### 4. On-Device Document Parsing, Security & Privacy UX
- **Local Password-Protected PDF Parsing (`CreditCardStatementPdfParser`)**: Uses `PdfBox-Android` entirely offline to unlock bank statements (supporting per-card saved passwords and DOB-based hints) and extract statement/due dates, total/min dues, spends, payments, rewards, and cashback.
- **Multi-Layer Privacy Masking (`FinancialPrivacyManager`)**:
  - Global top-bar privacy eye masks/reveals all currency figures (`₹ ••••••`) across screens.
  - **Isolated Salary Privacy Toggle** keeps salary inflows hidden by default on every app launch, decoupled from the global toggle.
  - **App Lock (`SecurityManager`)**: Configurable PIN passcode and Android Biometric / Fingerprint authentication gate.
- **Custom Canvas Charts & Domain Inputs**: Built custom Jetpack Compose `Canvas` trajectory line/area charts, donut allocation charts, and bar visualizations with zero third-party chart bloat, plus `MathAmountTextField` for inline arithmetic (`15000+4500+250`) directly inside amount inputs.

---

## ✨ Complete Feature Breakdown

| Module | Key Capabilities |
| :--- | :--- |
| **📊 Executive Dashboard** | Live Net Worth & True Net Worth after debt, MoM/QoQ/6M/YoY/All comparisons, Target Net Worth Goal progress bar, Portfolio View filters, Canvas charts, Financial Pulse, FIRE Readiness, Loans/Insurance & Money Lent cards. |
| **💼 Holdings & 27+ Categories** | Cash & Banking, Investments (MF, Indian/US Stocks, Digital & Physical Gold, FD, RD, Bonds, Real Estate, Crypto, **Digital Property**, REITs, Money Lent), Retirement (EPF, NPS, PPF, SSY), Benefits, and Custom Categories. |
| **🗓️ Monthly Valuation Entry** | Auto-created current month with `Unreviewed` badge, 1-tap **"Copy Prev Month"**, 1-click **"Apply SIPs/EMIs"**, internal Asset Transfers, full-width math-enabled amount inputs, and per-asset live P&L (%). |
| **🤝 Money Given / Lent** | Track loans given to friends/family **With or Without Interest**, tenure-based due date reminders (**Overdue**, **Due Soon**, **Upcoming**), expected receivable math, and 1-tap **✓ Returned** settlement. |
| **📈 Reports & Insights** | Dedicated bottom-bar tab with `Wealth`, `Cash Flow & Lent`, and `FIRE & Tax` views, Period A vs. B diff breakdown, Debt Service Ratio (DSR), Emergency Fund Runway, and multi-format export (CSV/TXT/JSON). |
| **💳 Credit Cards & PDF Parser** | Credit limit & utilization tracking, billing cycle & due alerts, multi-statement ledger, and local `PdfBox` statement extraction. |
| **💰 Cashback & Refunds** | Independent ledger with quick **+ Refund** / **+ Cashback** actions, merchant chip auto-memorization (*Amazon, Flipkart, Swiggy, Zomato, custom merchants*), and Overall/Monthly/Yearly analytics. |
| **🧾 Expenses & Recurring Flows** | Categorized expense tracker with inline `+`/`-`/`*`/`/` bill summing, recurring SIPs, RDs, interest/principal payouts, salary/coupons, and auto-populated fixed monthly expenses. |
| **🏦 Loans & Insurance Vault** | Tracks Home, Car, Personal, Gold & Education loans with amortization progress; Term Life, Health, Motor & Critical Illness policies with renewal tracking and nominee details. |
| **🧮 37+ Financial Calculators** | **SIP & Wealth** (Target SIP, Step-Up, Lumpsum, CAGR, ROI), **Retirement & FIRE** (FIRE 25x, SWP, NPS, EPF, APY, Gratuity), **Govt. Schemes** (PPF, SSY, NSC, SCSS, MIS), **Loans/Deposits** (FD, RD, EMI, Flat vs. Reducing), **Tax/Salary** (New vs. Old Tax Regime, HRA, GST, TDS, Inflation), **Trading** (XIRR, Stock Average, Brokerage/STT). |
| **🤖 Wealth AI Assistant** | Tool-augmented financial assistant (`FinanceAgent`, `ToolRegistry`) integrated with Firebase AI Logic to query ledger metrics and run deterministic finance tools. |
| **☁️ 15-Domain Master Backup** | Single versioned JSON backup (`FULL_MASTER_BACKUP`) covering all 15 app domains (Profile, FIRE settings, Snapshots, Categories, Assets, Valuations, Flows, Views, Expenses, Loans, Insurance, Cards, Statements, Cashbacks) + daily local auto-backups. |

---

## 🛠️ Tech Stack

| Layer | Technologies & Libraries |
| :--- | :--- |
| **Language & Concurrency** | Kotlin `2.2.10`, Kotlin Coroutines & `Flow` / `StateFlow` (`1.10.2`) |
| **UI & Design System** | Jetpack Compose (BOM `2024.09.00`), Material Design 3, Compose Navigation (`2.8.9`), Custom `Canvas` Charts |
| **Database & Persistence** | AndroidX Room (`2.7.0`) with KSP (`2.3.5`), SQLite Migrations (`v1 ➔ v8`), 13 `@Entity` tables, 6 DAOs |
| **Document & Image Processing** | `PdfBox-Android` (`2.0.27.0`) for PDF parsing, Coil Compose (`2.7.0`) |
| **Networking, JSON & AI** | Retrofit (`2.12.0`), OkHttp (`4.10.0`), Moshi (`1.15.2` + KSP codegen), Firebase AI Logic (`firebase-bom:34.17.0`) |
| **Testing & Verification** | JUnit 4, Robolectric (`4.16.1`), Roborazzi (`1.59.0`) Compose screenshot tests, `kotlinx-coroutines-test`, Compose UI `testTag`s |
| **Build Configuration** | AGP `9.1.1`, Gradle Kotlin DSL, Java 11, `minSdk = 24`, `targetSdk = 36`, `compileSdk = 36` |

---

## 📂 Project Package Structure

```text
app/src/main/java/com/example/
├── MainActivity.kt                      # Edge-to-edge host activity & biometric/PIN lock wrapper
├── ai/                                  # Wealth AI assistant (FinanceAgent, ToolRegistry, MCP/LLM tools)
├── data/
│   ├── local/
│   │   ├── AppDatabase.kt               # Room DB v8 (13 Entities, MIGRATION_5_6..MIGRATION_7_8)
│   │   ├── DatabaseInitializer.kt       # 27+ default categories (incl. Digital Property), views & flows
│   │   ├── dao/                         # PortfolioDao, ExpenseDao, LoanDao, InsuranceDao, CreditCardDao, CashbackRefundDao
│   │   └── entity/Entities.kt           # All 13 Room @Entity schemas
│   └── repository/                      # PortfolioRepository (auto-fill & sync), Loan, Insurance, CreditCard, Cashback, FIRE, Profile repos
├── domain/
│   ├── engine/                          # UnifiedFinancialEngine & ReportingAnalyticsEngine
│   ├── finance/                         # XirrEngine, FinanceCalculators, LoanCalculators
│   └── model/                           # PortfolioModels, FireModels, LoanInsuranceModels, ReportingModels
├── ui/
│   ├── components/                      # Custom Canvas charts, MathAmountTextField, DateFieldWithPicker, Privacy & Backup dialogs
│   ├── navigation/AppNavigation.kt      # Type-safe bottom navigation & multi-module routing
│   ├── screens/                         # 17 feature modules (dashboard, portfolio, monthlyupdate, reports, expenses,
│   │                                    # creditcards, cashback, moneylent, recurring, loans, insurance, calculators, ai,
│   │                                    # categories, settings, security, more)
│   └── theme/                           # Royal Blue / Indigo / Emerald Material 3 Theme, Color & Typography tokens
└── util/                                # CloudBackupManager, AutoBackupManager, CreditCardStatementPdfParser,
                                         # InvestmentStatementParser, MathExpressionEvaluator, FinancialPrivacyManager, SecurityManager
```

---

## 🚀 Getting Started & Building

### Prerequisites
- **Android Studio** Ladybug / Meerkat or newer
- **JDK 11+**
- **Android SDK**: `minSdk = 24` (Android 7.0), `targetSdk = 36`, `compileSdk = 36`

### Build & Run
1. Clone the repository and open the project root in Android Studio:
   ```bash
   git clone https://github.com/pspcps/Wealth-Management-Portfolio-Tracker.git
   ```
2. Let Gradle sync dependencies.
3. Build the debug APK or launch on an emulator/device:
   ```bash
   gradle assembleDebug
   ```

### Running Unit, Robolectric & Screenshot Tests
All core calculations (`PortfolioCalculationsTest`, `CashbackRefundLogicTest`), Robolectric UI/database flows (`ExampleRobolectricTest`), and Roborazzi snapshot tests (`GreetingScreenshotTest`) run locally on the JVM without requiring an emulator:
```bash
gradle :app:testDebugUnitTest
```
