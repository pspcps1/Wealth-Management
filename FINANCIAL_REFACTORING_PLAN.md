# Wealth Management & Portfolio Tracker
## Unified Financial Model, Architecture, UX & Data Integrity Fix Plan

**Document Version:** 1.0  
**Purpose:** Consolidate the application audit with a strict financial-domain model (`Transaction / Event → Valuation → Financial Engines → UI / Reports`) ensuring zero double-counting, true Net Worth accounting, XIRR vs TWRR separation, and clean 5-tab navigation.

## Core Financial Invariants Enforced
1. **True Net Worth** = `Total Assets (Liquid + Investments + Retirement + Property + Principal Receivables) - Total Liabilities (Loan Outstanding + Credit Card Unpaid Dues)`.
2. **Exclusions from Net Worth**: Insurance Sum Assured, Unused Credit Card Limits, Future Expected Interest on Money Lent, Future SIPs/Salary, and Projected FIRE Corpus are **never** added to Assets or Net Worth.
3. **Internal Transfers**: Moving funds between accounts (`Bank -> Mutual Fund`, `FD -> Bank`) changes asset composition with **Net Worth impact = 0**.
4. **Loan EMI Split**: Monthly EMI is decomposed into **Interest Component** (financial cost/expense) and **Principal Component** (liability reduction) using reducing-balance amortization mathematics.
5. **Performance Metrics**:
   - **XIRR**: Money-weighted annualized return using dated cash flows.
   - **TWRR**: Time-weighted rate of return chaining sub-period returns independent of external cash inflows/outflows.
   - **Real Return**: Inflation-adjusted return `((1 + Nominal) / (1 + Inflation)) - 1`.
6. **Monthly Cash Flow Waterfall**: Explicitly separates `Net Income` into `Living Expenses (Essential + Discretionary)`, `Insurance Premiums`, `Debt Interest`, `Debt Principal Repayment`, `Investment Contributions (SIPs/RDs)`, and `Remaining Unallocated Cash`.
7. **Navigation & Privacy**:
   - 5-tab primary bottom navigation (`Dashboard`, `Holdings`, `Entry`, `Expenses`, `More`).
   - Synchronized period state (`SelectedFinancialPeriodManager`) across `Dashboard`, `Monthly Entry`, and `Expenses`.
   - Centralized privacy-aware formatting (`CurrencyFormatter` + `GlobalPrivacyEyeButton`) across all screens including `CreditCardsScreen`.
