# <img src="docs/wealth-management.svg" width="36" height="36" align="absmiddle" alt=""> Wealth Management

An offline-first Android tracker for Indian households. Review investments month by month, compare returns, reconcile passive income and estimate income tax for each family member.

## Start here

1. **Dashboard** opens the combined portfolio. Swipe the bottom menu for Reports, Cards, Cashback, Money Lent, Loans, Insurance and Review. Tap the profile bar above the current screen, or the name in **Review**. Rename **Me** or add profiles. Existing investments belong to **Me** after upgrading. Choose **Household** for the combined view.
2. Choose **Import** on Dashboard or Holdings for a JSON snapshot or broker statement. Check the person, month, matching holdings and total. Use **Entry** for savings, cash, bonds, FDs, property or manually valued assets.
3. Confirm each month's closing values. Enter actual contributions and withdrawals when available, especially for redemptions. Review any carried balances before relying on returns.
4. Use **Returns** to compare investments and expand **History & ownership** for recent balances or to move an entire holding to another profile. Its income history moves with it.
5. Use **Income** to check payouts and **Tax Planner** to review payslips and plan taxes. The eye button reveals masked figures.

Use the profile switcher on Dashboard, Holdings, Entry, Expenses, Reports, Cards, Cashback, Money Lent, Loans, Insurance, More and recurring payments. Select the person **before** entering details. Review has the same picker in its heading. Household combines the records and defaults new unassigned entries to **Me**. Switch to a person to enter their expenses, pay, debts, insurance, cards and investments. Goals, settings, categories and planning assumptions remain shared. Profiles group records in one local database and share the same app lock. Current household net worth deducts active loans and unpaid card balances. Historical reviews show assets because the app does not maintain a historical balance for every liability.

**More** keeps import, recurring flows, calculators, categories and settings together.

## Monthly money recap

On opening or returning to Dashboard, the app prepares the previous calendar month on the device in the background. A coloured play ring around the avatar indicates an unseen recap. Tap the avatar to play it, or tap the Dashboard title to edit your profile. Switch profiles to replay a different person’s recap. Demo and personal viewing history are separate. The ring needs at least one confirmed balance for the previous month. Carried balances alone do not create a story.

The eight animated 9:16 cards cover assets, changes, allocation, gains since cost, monthly gains, return rankings, passive income and next month’s scheduled savings. Tap the left or right side to navigate, hold to pause, or use the playback controls. Closing the story or leaving the app ends the reveal. **Amounts are visible inside a recap you open**, even if Dashboard is masked. Opening the recap does not change the rest of the app’s privacy setting. Nothing is posted or sent externally.

## Appearance

Open **More → Settings → Theme colour** to choose Lagoon (the default), Plum or Classic blue. The selection applies immediately to all profiles on the device. Full backups include this preference. Older full backups without a colour choice preserve the current setting.

## Try the eight-month demo

Open **More → Settings → Load 8-Month Sample Data**. The sample opens on Dashboard and ends in the current month. **Exit demo** returns to your personal portfolio. The demo uses a temporary in-memory database and excludes sample entries from daily backups. Use synthetic entries while exploring. Device preferences and planning settings remain shared.

Use Household for the totals below. Switch to Me, Partner or Parent to check the same ledger by person. The final month includes ₹1,05,24,800 in assets, of which ₹40,76,800 is invested in financial instruments. The remainder is ₹62,00,000 property, ₹30,000 lent and ₹2,18,000 in cash and benefits. Financial investment cost is ₹31,82,000, leaving ₹8,94,800 in unrealised gains. Net worth deducts loans and outstanding cards separately.

- **Tax Planner → Me** shows payslips, a declaration and payroll rules.
- **Review → Income** shows a monthly bond and a quarterly coupon, with TDS. **Holdings** includes a redemption in month six, multiple dated fund purchases, gold, PPF, NPS and EPF.
- **Reports → Forecast** shows a six-month RD and quarterly PPF deposits starting after the final statement. Compare the bar chart at 2, 5 and 10 years. **Reports → Categories** needs 13 consecutive closing statements for a 12-month return. The eight-month demo intentionally leaves that field blank.
- **Cards**, **Cashback**, **Money Lent**, **Loans**, **Insurance**, **Expenses** and **SIPs & recurring** contain sample records. The demo does not touch personal backups or simulate private PDF uploads.

If you used an older sample loader, keep any backup made before that load. Older versions could replace personal records. Updating the app cannot reconstruct deleted records.

## Portable backup and recovery

Each full backup contains the entire saved history across all profiles. Selecting a reporting category, month or investor does not limit the archive. The monthly snapshot export covers only the selected month. Save any edits before exporting.

Use **More → Settings → Export Backup** and save the JSON to a private location outside the app. Copy it to the new device before uninstalling. The version 4 archive contains every profile, all months, categories, views, investment values, dated transactions, recurring schedules, receipts, tax declarations, payslips, expenses, liabilities, cards, statements, rewards, insurance, goal tags, allocation targets, FIRE settings, custom reward sources, the profile photo and linked documents. The same format powers daily backups. Keep a separate copy outside app-specific storage, which Android removes when uninstalling.

**These archives are unencrypted.** Anyone with the file can read the finances and extract saved documents. Daily backups may be stored in shared Documents/portfolioBackup. Daily backups require a fresh opt-in after upgrading because the files now contain originals. Enable them in Settings only if that location is suitable. Device locks, biometric credentials, PDF passwords, app permissions and installed AI models stay off the archive. Keep statement passwords separately.

Open **Settings → Restore Backup → Device backups** or **Browse Backups** for the same newest-first list. Dated backups use the date in their filename even when copied to another phone. Other files use their source modification time. Android controls sorting inside the separate Drive and Files picker.

Daily backup and **Backup Now** keep 15 calendar days of dated backups, including today. Each successful save removes older daily files in that location where Android grants access. Cleanup skips manual exports, Downloads, the latest copy and private pre-restore recovery files. Opening the list never deletes backups.

Use **Settings → Restore Backup** to pick the full JSON file. Confirm only when you intend to replace the whole household. The app verifies the checksum, validates record links, saves a private recovery file in Browse Backups and replaces the ledger in a Room transaction. It then restores profile and planning preferences. A checksum detects accidental damage but cannot prove who supplied a file. Use only trusted files. Older JSON backups and monthly snapshot imports follow the legacy merge path.

Saved payslip PDFs, card statement PDFs and brokerage spreadsheets can be retrieved from **Settings → Saved documents**. Historical uploads whose originals were discarded by earlier versions cannot be rebuilt. Monthly snapshot JSON imports also retain the submitted JSON. Pasted spreadsheet rows are stored as records. Full JSON generation and import currently require enough memory for the archive and embedded files.

## Connected planning

The active profile and month feed Dashboard, Reports and **More → Calculators**. The app waits for Room and initial balances before showing the dashboard. A confirmed take-home amount replaces that person's scheduled salary. Salary, meal credits and other regular inflows do not earn an investment return. Scheduled investments affect forecasts. A statement or posted transaction is required for historical performance.

- **SIP → Portfolio + SIP** starts with the selected mutual funds and their scheduled contributions. Enter only the extra SIP. Compare projected value of current holdings, new deposits and growth. The SIP-only mode remains available.
- **Reports → Forecast** starts at 8% per year. Each year shows **Stop** (current holdings grow without new deposits), **Continue** (holdings plus scheduled deposits and the optional additional SIP), annual contributions and the gap. For mutual funds, select **Category → Mutual Funds (MF)** to compare SIPs alone. Overall includes other scheduled investments such as RD and PF in Continue. Effective monthly growth is (1 + annual rate) raised to 1/12. Add instalments at month end, respecting start, end and frequency. The projection shows nominal amounts before tax and fees. Category rates override the common rate. Scenario changes are temporary. CSV includes the uniform 8% baseline.
- **FIRE** starts with financial investments less current debt, reserving debt before compounding a positive balance. Cash, benefits, property and receivables are excluded from that corpus. Net worth includes all recognised assets. Monthly spending uses the greater of recorded expenses and scheduled bills to limit overlap. When neither is available, the saved assumption applies. Check partial months. Scheduled investment rules override the fallback monthly investment. Target today equals annual spending divided by the withdrawal rate. The simulation inflates the target monthly, steps contributions up annually and stops after 60 years. Adjust saved assumptions on Dashboard or try temporary changes in Calculators.
- **Entry → Mutual Funds (MF)** accepts a statement XIRR without a purchase date. Enter the invested amount and current value for a new holding. For existing balances, tap **Enter statement XIRR (%)**. The estimate uses the statement date or the selected month end, capped at today. The holding period in days is `365 × ln(value / cost) / ln(1 + XIRR / 100)`, rounded to the nearest day. This is the equivalent date for a single purchase. Multiple SIPs, sales or payouts make the real first purchase date indeterminate. Zero rates, inconsistent signs and nonpositive values cannot yield a reliable date. Supplied rates stay with their month and never generate transactions or replace recorded dates. Use **SIPs, purchases & redemptions** on the fund to enter actual dated transactions in each relevant month. Include the opening buy if you itemise all purchases in that same month. A redemption is entered as a positive amount using **Redeem**. The app signs it as a withdrawal. Check the remaining cost against the statement. A missing date, inconsistent trade totals or a holding period shorter than a day can leave XIRR unavailable.
- **Holdings → select a holding → Dated trades & XIRR** records all buys and redemptions for the selected month, with their actual dates. Check the closing value and remaining cost. Saving replaces that month’s flow totals without adding them again. A purchase before the first statement belongs in asset details. XIRR uses dated cash movements, gross distributions and closing value on an actual/365 basis. Missing dates or inconsistent totals can prevent an annualised result. A monthly return remains available where balances support it.
- **Reports → Categories** includes property for asset-class comparison. Expand a category to inspect holdings, net deposits, distributions, cost and returns. Monthly gains use opening and closing balances adjusted for external flows. The annual rate links 12 monthly returns. Realised gain from a sale uses proceeds less the reduction in cost, adjusted for contributions. This is a performance measure, not a tax-lot calculation.

## Import and update

Use a text CSV, TSV, first-sheet XLSX or paste rows with headers. For example, these are fictitious mutual fund holdings.

```csv
Scheme Name,Folio,Invested,Current Value
Example Equity Fund,101,"1,20,000.50","1,31,450.25"
Example Debt Fund,102,50000,53100
```

For a percentage-only mutual fund update, confirm the profile and month and use a CSV, TSV or XLSX with these columns. Omit the folio if the name is unique. The import requires an existing matching monthly balance. Include **Invested** and **Current Value** for new funds. Use an explicit percentage or percentage points (0.5 means 0.5%). XLSX cells with percentage styles use their displayed rate. Monthly JSON holdings accept numeric `xirrPercent` and optional `statementAsOf` (YYYY-MM-DD).

```csv
Scheme Name,Folio,XIRR
Example Index Fund,1234,12.5%
```

**Product terms in Entry** follow the selected category. Bonds support face value, first coupon, payment cycle, principal repayment, interest basis and TDS. Fixed deposits offer periodic interest or maturity with compounding. For digital gold, enable **Sovereign Gold Bond** only if applicable. RDs use the instalment and frequency with the first instalment included at opening. The linked recurring rule begins one interval later and ends before the maturity month. The RD maturity estimate assumes all instalments were paid on schedule, equal months and the selected compounding frequency. Confirm actual income separately. Money lent uses the lending form.

For stocks try `Symbol,ISIN,Quantity,Average Price,LTP`. Select the type explicitly when a broker mixes headers. Review the preview for missing data. Use a full backup for moving household data to a new device.

- Matching uses owner and category, stock ISIN or fund scheme and folio, with a unique name fallback. Identical repeated rows collapse. Conflicting or ambiguous matches stop the import.
- **Update existing holdings** updates matching monthly valuations. Turn it off to add only new holdings. Holdings omitted from the file stay in place. An explicit zero is a valid closing value.
- A statement is a snapshot. It cannot reconstruct historical purchase dates or actual sale proceeds. The first import provides a baseline. Enter correct purchase dates and cash flows for meaningful XIRR.
- **Import → Import portfolio snapshot · JSON** opens a file picker and a paste option. Check the month, holding count, balance and recurring items. The preview adds the rows and ignores any stale header total. A settled loan with a zero closing value stays in history and contributes no principal to assets or cost. Older files without owner IDs use the selected person, or **Me** in Household. A file with conflicting owner IDs is rejected in an individual view. Use Household for a file with multiple profiles. The app keeps known profile IDs. An optional `profiles` array with `id` and `name` for each owner allows a unique matching name to reconnect a profile on a new device. New UUIDs without names receive temporary names you can edit in Review. Recurring items match by owner, type and name.
- **Several months in one JSON**. Use the same picker for a file with a `portfolioMonths` array. Each month needs a distinct `snapshotId` in YYYY-MM format and a nonempty `holdings` list. Put `recurringSips` only on the latest month. Keep owner, category and holding name consistent across months and mark historical-only holdings `INACTIVE` so they stop carrying forward. The preview shows the period, count of monthly balances and latest total. A multi-month import adds missing records only. It keeps saved balances (including zero) and existing schedules. Conflicting positive holdings under other names in a covered profile and month stop the import. All months succeed or roll back together. Use **Full backup** to transfer documents, expenses, tax plans and other app settings.

- Snapshot files only restore the fields they contain. Check missing bond schedules, TDS rates and purchase dates in Entry. A full backup is needed for other profiles, receipts and payslips.
- Independently calculated portfolio XIRR needs actual transaction dates. Investments with missing dates still show their rupee gains. Reports compare recorded balances and cash flows through the selected period. Planned SIPs do not count as a second deposit.
- The equity sale scenario covers dated Indian shares and ELSS, assuming eligible transactions and an unused annual exemption per taxpayer. It excludes other funds, prior sales, losses, surcharge and cess. Do not add that hypothetical amount to salary tax.

A minimal monthly snapshot can look like this. You can import the same file again after updating a balance.

```json
{
  "snapshotId": "2026-06",
  "holdings": [
    {"name": "Example fund", "categoryId": "mutual_funds", "investedAmount": 10000, "currentValue": 10750}
  ],
  "recurringSips": [
    {"name": "Example fund SIP", "type": "SIP", "monthlyAmount": 1000, "startMonth": "2026-06"}
  ]
}
```

If a holding has no entry for a month, the balance can carry forward from its latest earlier statement. A warning identifies carried balances. Check them in **Entry**. Deposits and withdrawals do not repeat, and a recorded zero stays zero.

## Understand the reports

- **Review → Overview and Returns** use current investment value minus remaining cost for an unrealised gain. One confirmed statement is enough. Monthly comparisons require consecutive confirmed balances for the same holding. The gain equals closing value less opening value and net deposits, plus gross payouts. If recorded flows are absent, a change in cost is an estimate of net deposits. Check redemptions and transfers. Cash, meal balances and loans to others stay out of the return ranking. Statement XIRR applies only to the supplied month.
- **Review → Income** separates scheduled payouts from confirmed receipts. Use Entry to supply missing deposit or bond terms. The monthly cash plan shows scheduled salary, benefits and SIPs separately from performance. Tax estimates need income details for the selected person.

- **Dashboard** shows your selected asset balance and, for the current month, net worth after loans and credit card dues. Choose a comparison period and tap the change to see opening value, deposits and withdrawals. Income and expenses follow your profile selection.
- **Investment performance** on Dashboard and Holdings compares investments by percentage. Tap a row to see the rupee calculation. **Since cost** works with a single snapshot. **Monthly** needs two consecutive confirmed balances. The comparison on Holdings follows the search and category filters.
- **Reports → Category** sits below the date range and defaults to **Overall**. It includes only investment categories with a recorded positive balance, cost or contribution for the active profile through the selected month. The selection follows Summary, Categories, Forecast, Wealth, Portfolio, Cash Flow, Tax, Custom and the corresponding CSV and PDF exports. The summary chart shows individual holdings within the selected category. Selecting real estate projects that category separately. Your home remains excluded from the general investment forecast and FIRE corpus. Clear the filter with ×. Debt, liquidity, FIRE and protection use the full profile, as those calculations require the household or investor’s complete finances. Investment forecasts include only scheduled deposits in scope. Editable scenarios stay on screen and exports use the 8% baseline.
- **Reports → Summary** opens with a ring chart of investment value by category. Tap a category for its share and amount. Tap one of the last six saved months to compare value and cost. The next chart ranks the largest gains and losses in rupees since purchase. A single statement cannot show a monthly return.
- **Cash flow** separates net salary saved from payslips, investment receipts after TDS, principal returned, investment contributions and expenses. **Cash Flow** compares recurring plans with recorded entries. The plan includes estimated premiums and debt payments. The app cannot confirm a payment from a schedule.
- Reveal amounts before exporting. The **PDF** includes the charts, a balance sheet and a paginated list of investments. The **CSV** separates actual receipts from plans and includes monthly values and cost. Both files contain private figures.
- **Reports → Portfolio → Set my targets** enables allocation comparisons. Existing saved targets are retained.

**Monthly gain** = closing value − opening value − contributions + withdrawals + gross income received. The ranking divides gain by opening value. It is a simple monthly comparison and does not weight the dates of cash flows. Cash balances, copied balances, and holdings without a positive opening value are excluded. Where explicit flows are absent, changes in invested cost approximate capital movements. A scheduled SIP alone is not proof of payment.

**Bond and FD income** uses face value (or initial investment), annual rate, coupon frequency, optional first coupon date, principal repayment terms and maturity. Set estimated TDS to zero when no withholding is expected. Equal periods assume a full first coupon. Actual/365 uses the actual number of days and a fixed denominator of 365. Amortisation reduces the interest base. At maturity the remaining principal is separate from income.

Confirm the gross amount, TDS, principal and bank date from **Income**. Edit the same receipt to correct it. Use **Record income** for additional taxable income such as dividends. Only confirmed receipts appear in received totals. The calendar shows estimates, without holiday adjustments. Update actual bank and investment balances separately. Avoid entering the same payout twice.

## Salary and tax

- Choose one person in **Tax Planner**. Select a text-based PDF, enter a PDF password if needed, then verify actual monthly gross, employee PF, income tax, professional tax, net pay and meal benefit before saving. Scans and unfamiliar layouts may require manual entry. One record per person and month replaces the previous record. Combine multiple employers for a month.
- **Automatic monthly credits** is opt-in. Confirm take-home pay, total monthly EPF credit excluding EPS, and meal benefit. Choose existing accounts or create new ones. Blank amounts disable that credit. Starting next month, opening the app posts credits once per month and catches up on missed months. Manually recorded closing balances take priority. These are local ledger entries. No bank transfers, Gmail access or SMS permissions are involved.
- The **new regime** is selected by default. Compare both regimes and enter annual declarations. The salary projection uses the mean gross pay of saved months × 12 unless overridden. Only recorded employee PF, professional tax, income receipts and tax credits are automatic. Professional tax reduces old-regime salary only. Missing payslips can overstate tax remaining because projected TDS is never treated as paid. Enter other eligible investments, planned PF, exemptions, projected ordinary income and other tax paid separately. Do not repeat imported figures. Portfolio appreciation is not treated as realised taxable income.
- The estimate covers resident individuals with ordinary slab income for FY 2025–26 and FY 2026–27. It includes standard deductions, age bands for the old regime, selected deductions, rebate, marginal relief, surcharge and 4% cess. Enter eligible health deductions after checking individual and parental limits. Special-rate capital gains, business income, losses, clubbing, interest and penalties are outside this estimate. Verify eligibility, Form 16, AIS and Form 26AS before filing.
- **Save tax summary as image** writes a PNG to a destination you select after revealing amounts. It omits the original PDF and account identifiers. Treat the image as private.

Reference material includes the [Income Tax Department guide for salaried individuals](https://www.incometax.gov.in/iec/foportal/help/individual/return-applicable-1) and the [Union Budget](https://www.indiabudget.gov.in/). Check the applicable year's law before using estimates for payments.

## Build and test

Use JDK 21, Android SDK Platform 36.1, Build Tools 36.0.0 and a recent Android Studio compatible with AGP 9.1.1. The app targets API 36 and supports API 24+. Set `ANDROID_HOME` or configure `sdk.dir` in `local.properties`.

```sh
git clone https://github.com/pspcps1/Wealth-Management.git
cd Wealth-Management
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

Gradle 9.3.1 is pinned by the included wrapper. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Android generates a local debug key. A build signed with a different key cannot update an existing installation in place. Back up your data before changing builds. Release signing and optional Firebase features require your own configuration.

Room schema 13 adds nullable monthly statement XIRR and valuation date columns. Room schema 12 adds dated trades and document chunks with a non-destructive migration. Room schema 11 adds ownership to expenses, recurring flows, loans, policies, cards and cashback. Existing entries default to **Me** and linked flows use the investment owner. Full backups preserve ownership. Room schema 10 preserves existing salary slips and adds optional professional tax, net pay and meal amounts. Schema 9 adds investment owners, income records, salary slips and annual declarations through a migration from version 8. Full JSON backups include those records. Store exported backups securely. Do not commit real statements, salary documents, local settings, signing files or backups.
