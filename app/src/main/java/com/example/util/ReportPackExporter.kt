package com.example.util

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.domain.model.ComprehensiveAnalyticsPack
import com.example.domain.model.ReportCategoryTab
import com.example.ui.components.CurrencyFormatter
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ReportPackExporter {

    fun exportAndShareCsv(
        context: Context,
        pack: ComprehensiveAnalyticsPack,
        activeCategory: ReportCategoryTab
    ) {
        if (CurrencyFormatter.isMasked) {
            Toast.makeText(context, "Show amounts before exporting a financial report.", Toast.LENGTH_LONG).show()
            return
        }
        try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val fileName = "Wealth_Report_${activeCategory.id}_$timestamp.csv"
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, fileName)

            val sb = StringBuilder()
            sb.appendLine("Section,Metric / Holding,Category / Type,Baseline / Cost,Current / Actual,Change / Gain,Notes / Status")

            val category = pack.investmentCategory
            if (category != null) {
                val label = category.replace('"', '’').replace(',', ' ')
                sb.appendLine("Scope,Investment category,$label,,,,${pack.activeSnapshotLabel}")
            }
            // 1. Wealth Summary
            val nw = pack.netWorthReport
            val attr = pack.netWorthAttribution
            val opening = pack.netWorthTrend.find { pack.hasOpeningBalance && it.label == pack.comparisonSnapshotLabel }
            sb.appendLine("1. Wealth,Total Assets,Assets,${opening?.totalAssets ?: ""},${nw.totalAssets},${opening?.let { nw.totalAssets - it.totalAssets } ?: ""},${pack.activeSnapshotLabel}")
            if (category == null) sb.appendLine("1. Wealth,Total Liabilities,Liabilities,,${nw.totalLiabilities},,Current loans and card dues")
            if (category == null) sb.appendLine("1. Wealth,Net Worth,Net Worth,${if (pack.hasOpeningBalance) attr.startingNetWorth else ""},${nw.trueNetWorth},${if (pack.hasOpeningBalance) attr.totalNetWorthChange else ""},${pack.activeSnapshotLabel}")
            if (pack.hasOpeningBalance) {
                sb.appendLine("1. Wealth,Change after deposits,Attribution,,${attr.marketMovementContribution},,${attr.periodLabel}")
                sb.appendLine("1. Wealth,Net deposits,Attribution,,${attr.capitalAndSavingsContribution},,${attr.periodLabel}")
            }

            // 2. Portfolio Holdings
            val pf = pack.portfolioReport
            pf.allHoldingsPerformance.forEach { h ->
                sb.appendLine(
                    "2. Portfolio,\"${h.asset.name.replace("\"", "\"\"")}\",\"${h.categoryName}\",${h.investedCapital},${h.currentValue},${h.unrealizedGain},\"ROI ${String.format(Locale.US, "%.1f", h.roiPercent)}% | ${h.geography}\""
                )
            }

            pack.performanceByCategory.forEach { row ->
                val category = row.name.replace('"', '’').replace(',', ' ')
                sb.appendLine("Categories,$category,Cost and value,${row.cost},${row.value},${row.value - row.cost},Unrealised")
                sb.appendLine("Categories,$category,Returns (%),${row.monthly ?: ""},${row.annual ?: ""},${row.gain ?: ""},1 month / 12 months / gain this month")
            }
            pack.plan?.let { plan ->
                for (end in plan.project(10, 8.0).drop(1)) {
                    val years = end.year
                    sb.appendLine("Forecast,$years years,8% holdings only,${plan.value},${end.existing},${end.existing - plan.value},No deposits")
                    sb.appendLine("Forecast,$years years,8% with deposits,${plan.value},${end.value},${end.value - plan.value - end.deposits},New deposits ${end.deposits}")
                }
            }
            with(pack.cashFlowReport) {
                if (category == null) sb.appendLine("3. Cash Flow,Net salary,Recorded,,${salaryRecorded ?: ""},,Payslips")
                sb.appendLine("3. Cash Flow,Gross investment receipts,Recorded,,$grossReceipts,,$receiptCount receipts")
                sb.appendLine("3. Cash Flow,TDS,Withheld,,$withholding,,Investment receipts")
                sb.appendLine("3. Cash Flow,Net investment receipts,Recorded,,${grossReceipts - withholding},,After TDS")
                sb.appendLine("3. Cash Flow,Principal returned,Recorded,,$principalReturned,,Excluded from income")
                sb.appendLine("3. Cash Flow,Expected interest,Schedule,$scheduledInterest,,,After TDS")
                if (category == null) sb.appendLine("3. Cash Flow,Expenses,Recorded,,$recordedExpenses,,Outflow")
                sb.appendLine("3. Cash Flow,Investment deposits,Contributions,$plannedInvestments,$actualInvestments,,Monthly")
            }
            pack.investmentHistory.forEach {
                sb.appendLine("2. Portfolio,Monthly value,${it.label},${it.investedValue},${it.portfolioValue},${it.portfolioValue - it.investedValue},Unrealised")
            }

            if (category == null) {
                // 4. Debt
                pack.debtReport.rankedByInterestRate.forEach { r ->
                    sb.appendLine(
                        "4. Debt,\"${r.loan.loanName}\",\"${r.loan.loanType}\",${r.loan.originalPrincipal},${r.loan.currentOutstanding},${r.monthlyInterestCost},\"Rate ${r.loan.interestRate}% | ${r.remainingMonths}m left\""
                    )
                }

                // 5. Liquidity
                val liq = pack.liquidityReport
                sb.appendLine("5. Liquidity,Eligible Liquid Assets,Runway,0,${liq.emergencyReport.eligibleLiquidAssets},${liq.effectiveRunwayMonths},\"Target ${liq.emergencyReport.targetRunwayMonths} Months\"")

                // 6. Goals
                pack.goalsAndFireReport.goals.forEach { g ->
                    sb.appendLine(
                        "6. Goals,\"${g.bucket.goal.label}\",Goal,${g.bucket.targetAmount},${g.bucket.currentAllocatedValue},${g.fundingGap},\"${String.format(Locale.US, "%.1f%%", g.bucket.progressPercent)} | ${g.projectedCompletionLabel}\""
                    )
                }

                // 7. Protection
                val prot = pack.protectionReport
                sb.appendLine("7. Protection,Total Life Cover,Term/Life,${prot.recommendedLifeCover},${prot.totalLifeCover},0,\"Adequacy ${String.format(Locale.US, "%.0f%%", prot.lifeCoverAdequacyPercent)}\"")
                sb.appendLine("7. Protection,Total Health Cover,Health,0,${prot.totalHealthCover},0,\"Annual Premium ${prot.annualPremiumOutflow}\"")

            }
            // 8. Tax
            pack.taxReport.gainBuckets.forEach { b ->
                sb.appendLine(
                    "8. Tax (Est.),\"${b.bucketName}\",\"${b.holdingPeriodRule}\",${b.realizedGain},${b.unrealizedGain},${b.estimatedTaxInr},\"${b.applicableTaxRateLabel}\""
                )
            }

            // 9. Custom Ad-hoc Selection
            pack.customReport.matchingAssets.forEach { item ->
                sb.appendLine(
                    "9. Custom Ad-Hoc,\"${item.asset.name.replace("\"", "\"\"")}\",\"${item.categoryName}\",${item.valueA},${item.valueB},${item.diffAmount},\"${pack.customReport.periodALabel} -> ${pack.customReport.periodBLabel}\""
                )
            }

            file.writeText(sb.toString())
            shareFile(context, file, "text/csv", "Export Financial Report CSV")
        } catch (e: Exception) {
            Toast.makeText(context, "CSV Export failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun exportAndSharePdfPack(
        context: Context,
        pack: ComprehensiveAnalyticsPack
    ) {
        if (CurrencyFormatter.isMasked) {
            Toast.makeText(context, "Show amounts before exporting a financial report.", Toast.LENGTH_LONG).show()
            return
        }
        try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val pdfFile = File(exportDir, "Wealth_Report_Pack_$timestamp.pdf")
            FileOutputStream(pdfFile).use { ReportGraphics.writePdf(pack, it) }
            shareFile(context, pdfFile, "application/pdf", "Share PDF Financial Report Pack")
        } catch (e: Exception) {
            Toast.makeText(context, "PDF Export failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.nameWithoutExtension)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
