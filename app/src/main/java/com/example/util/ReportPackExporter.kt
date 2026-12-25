package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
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
        try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val fileName = "Wealth_Report_${activeCategory.id}_$timestamp.csv"
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, fileName)

            val sb = StringBuilder()
            sb.appendLine("Section,Metric / Holding,Category / Type,Baseline / Cost,Current / Actual,Change / Gain,Notes / Status")

            // 1. Wealth Summary
            val nw = pack.netWorthReport
            val attr = pack.netWorthAttribution
            sb.appendLine("1. Wealth,Total Assets,Assets,${attr.startingNetWorth},${nw.totalAssets},${nw.totalAssets - attr.startingNetWorth},${pack.activeSnapshotLabel}")
            sb.appendLine("1. Wealth,Total Liabilities,Liabilities,0,${nw.totalLiabilities},0,Loans + Card Dues")
            sb.appendLine("1. Wealth,True Net Worth,Net Worth,${attr.startingNetWorth},${nw.trueNetWorth},${attr.totalNetWorthChange},${attr.periodLabel}")
            sb.appendLine("1. Wealth,Market Attribution,Attribution,0,${attr.marketMovementContribution},${attr.marketContributionSharePercent}%,Market Movement")
            sb.appendLine("1. Wealth,Savings & SIP Attribution,Attribution,0,${attr.capitalAndSavingsContribution},${attr.savingsContributionSharePercent}%,New Contributions")

            // 2. Portfolio Holdings
            val pf = pack.portfolioReport
            pf.allHoldingsPerformance.forEach { h ->
                sb.appendLine(
                    "2. Portfolio,\"${h.asset.name.replace("\"", "\"\"")}\",\"${h.categoryName}\",${h.investedCapital},${h.currentValue},${h.unrealizedGain},\"ROI ${String.format(Locale.US, "%.1f", h.roiPercent)}% | ${h.geography}\""
                )
            }

            // 3. Cash Flow Waterfall
            val cf = pack.cashFlowReport.waterfall
            sb.appendLine("3. Cash Flow,Salary & Passive Income,Inflow,0,${cf.netSalaryAndIncome},0,Monthly Inflow")
            sb.appendLine("3. Cash Flow,Essential Living Expenses,Outflow,0,${cf.essentialLivingExpenses},0,Needs")
            sb.appendLine("3. Cash Flow,Discretionary Expenses,Outflow,0,${cf.discretionaryLivingExpenses},0,Wants")
            sb.appendLine("3. Cash Flow,Insurance Premiums,Outflow,0,${cf.insurancePremiumsMonthly},0,Normalized Monthly")
            sb.appendLine("3. Cash Flow,Debt Interest,Outflow,0,${cf.debtInterestComponent},0,Interest Cost")
            sb.appendLine("3. Cash Flow,Debt Principal,Outflow,0,${cf.debtPrincipalComponent},0,Liability Reduction")
            sb.appendLine("3. Cash Flow,Investment Contributions,Investment,0,${cf.investmentContributions},0,SIPs + RDs")
            sb.appendLine("3. Cash Flow,Free Remaining Cash,Net Cash,0,${cf.remainingUnallocatedCash},0,Savings Rate ${cf.savingsRatePercent?.let { String.format(Locale.US, "%.1f%%", it) } ?: "N/A"}")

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
        try {
            val pdf = PdfDocument()
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(15, 23, 42)
                textSize = 16f
                isFakeBoldText = true
            }
            val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(15, 118, 110)
                textSize = 12f
                isFakeBoldText = true
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(51, 65, 85)
                textSize = 10f
            }
            val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(15, 23, 42)
                textSize = 10f
                isFakeBoldText = true
            }
            val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(100, 116, 139)
                textSize = 9f
            }
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(226, 232, 240)
                strokeWidth = 1f
            }

            // PAGE 1: Executive Wealth, Attribution, Portfolio & Cash Flow
            val page1Info = PdfDocument.PageInfo.Builder(595, 842, 1).create()
            val page1 = pdf.startPage(page1Info)
            val c1: Canvas = page1.canvas
            var y = 40f

            c1.drawText("EXECUTIVE FINANCIAL REPORT PACK", 36f, y, titlePaint)
            y += 16f
            c1.drawText(
                "Period: ${pack.comparisonSnapshotLabel} → ${pack.activeSnapshotLabel} (${pack.timeGranularity.label}) • Generated ${SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date())}",
                36f,
                y,
                mutedPaint
            )
            y += 14f
            c1.drawLine(36f, y, 559f, y, linePaint)
            y += 20f

            // Section 1: Wealth & Net Worth Attribution
            c1.drawText("1. WEALTH & NET WORTH ATTRIBUTION", 36f, y, sectionPaint)
            y += 16f
            val nw = pack.netWorthReport
            val attr = pack.netWorthAttribution
            c1.drawText("Total Assets: ${CurrencyFormatter.formatInr(nw.totalAssets)}", 36f, y, boldBodyPaint)
            c1.drawText("Total Liabilities: ${CurrencyFormatter.formatInr(nw.totalLiabilities)}", 220f, y, boldBodyPaint)
            c1.drawText("True Net Worth: ${CurrencyFormatter.formatInr(nw.trueNetWorth)}", 400f, y, boldBodyPaint)
            y += 15f
            c1.drawText(
                "Net Worth Change: ${CurrencyFormatter.formatInr(attr.totalNetWorthChange, showSign = true)} | Market: ${CurrencyFormatter.formatInrCompact(attr.marketMovementContribution)} (${String.format(Locale.US, "%.0f%%", attr.marketContributionSharePercent)}) | Savings/SIPs: ${CurrencyFormatter.formatInrCompact(attr.capitalAndSavingsContribution)} (${String.format(Locale.US, "%.0f%%", attr.savingsContributionSharePercent)})",
                36f,
                y,
                bodyPaint
            )
            y += 18f
            c1.drawLine(36f, y, 559f, y, linePaint)
            y += 18f

            // Section 2: Portfolio & Performance
            val pf = pack.portfolioReport.performance
            c1.drawText("2. PORTFOLIO & PERFORMANCE", 36f, y, sectionPaint)
            y += 16f
            c1.drawText("Invested Capital: ${CurrencyFormatter.formatInr(pf.investedCapital)}", 36f, y, bodyPaint)
            c1.drawText("Current Value: ${CurrencyFormatter.formatInr(pf.currentPortfolioValue)}", 220f, y, boldBodyPaint)
            c1.drawText("Unrealized Gain: ${CurrencyFormatter.formatInr(pf.unrealizedGain, showSign = true)}", 400f, y, boldBodyPaint)
            y += 15f
            c1.drawText(
                "XIRR: ${pf.xirrPercent?.let { String.format(Locale.US, "%.2f%%", it) } ?: "N/A"} | TWRR: ${pf.twrrPercent?.let { String.format(Locale.US, "%.2f%%", it) } ?: "N/A"} | Real Return: ${pf.realXirrPercent?.let { String.format(Locale.US, "%.2f%%", it) } ?: "N/A"} | Dividend/Interest: ${CurrencyFormatter.formatInrCompact(pack.portfolioReport.dividendAndInterestIncomeAnnual)}/yr",
                36f,
                y,
                bodyPaint
            )
            y += 16f
            pack.portfolioReport.topContributors.take(4).forEach { item ->
                c1.drawText(
                    "• Top Contributor: ${item.asset.name} (${item.categoryName}) — Value: ${CurrencyFormatter.formatInrCompact(item.currentValue)} | Gain: +${CurrencyFormatter.formatInrCompact(item.unrealizedGain)} (${String.format(Locale.US, "%.1f%%", item.roiPercent)})",
                    44f,
                    y,
                    bodyPaint
                )
                y += 13f
            }
            y += 8f
            c1.drawLine(36f, y, 559f, y, linePaint)
            y += 18f

            // Section 3: Cash Flow Waterfall
            val cf = pack.cashFlowReport.waterfall
            c1.drawText("3. MONTHLY CASH FLOW WATERFALL", 36f, y, sectionPaint)
            y += 16f
            c1.drawText("Net Salary & Inflows: ${CurrencyFormatter.formatInr(cf.netSalaryAndIncome)}", 36f, y, boldBodyPaint)
            c1.drawText("Essential Expenses: ${CurrencyFormatter.formatInr(cf.essentialLivingExpenses)}", 220f, y, bodyPaint)
            c1.drawText("Discretionary: ${CurrencyFormatter.formatInr(cf.discretionaryLivingExpenses)}", 400f, y, bodyPaint)
            y += 15f
            c1.drawText("Insurance Outflow: ${CurrencyFormatter.formatInr(cf.insurancePremiumsMonthly)}", 36f, y, bodyPaint)
            c1.drawText("Debt Interest: ${CurrencyFormatter.formatInr(cf.debtInterestComponent)}", 220f, y, bodyPaint)
            c1.drawText("Debt Principal: ${CurrencyFormatter.formatInr(cf.debtPrincipalComponent)}", 400f, y, bodyPaint)
            y += 15f
            c1.drawText("SIP & RD Contributions: ${CurrencyFormatter.formatInr(cf.investmentContributions)}", 36f, y, boldBodyPaint)
            c1.drawText("Remaining Free Cash: ${CurrencyFormatter.formatInr(cf.remainingUnallocatedCash)}", 260f, y, boldBodyPaint)
            y += 18f
            c1.drawLine(36f, y, 559f, y, linePaint)
            y += 18f

            // Section 4, 5, 6, 7, 8 Summary
            val debt = pack.debtReport.metrics
            c1.drawText("4. DEBT & 5. LIQUIDITY RESILIENCE", 36f, y, sectionPaint)
            y += 16f
            c1.drawText(
                "Total Debt: ${CurrencyFormatter.formatInr(debt.totalDebt)} | DSR: ${debt.debtServiceRatioPercent?.let { String.format(Locale.US, "%.1f%%", it) } ?: "0%"} | Debt/Assets: ${debt.debtToAssetRatioPercent?.let { String.format(Locale.US, "%.1f%%", it) } ?: "0%"}",
                36f,
                y,
                bodyPaint
            )
            y += 15f
            c1.drawText(
                "Emergency Runway: ${String.format(Locale.US, "%.1f", pack.liquidityReport.effectiveRunwayMonths)} Months (Target ${pack.liquidityReport.emergencyReport.targetRunwayMonths}M) | Eligible Liquid: ${CurrencyFormatter.formatInr(pack.liquidityReport.emergencyReport.eligibleLiquidAssets)}",
                36f,
                y,
                bodyPaint
            )
            y += 18f
            c1.drawLine(36f, y, 559f, y, linePaint)
            y += 18f

            c1.drawText("6. GOALS, 7. PROTECTION & 8. ESTIMATED TAX", 36f, y, sectionPaint)
            y += 16f
            val prot = pack.protectionReport
            c1.drawText(
                "Life Cover: ${CurrencyFormatter.formatInrCompact(prot.totalLifeCover)} | Health Cover: ${CurrencyFormatter.formatInrCompact(prot.totalHealthCover)} | Annual Premiums: ${CurrencyFormatter.formatInrCompact(prot.annualPremiumOutflow)}",
                36f,
                y,
                bodyPaint
            )
            y += 15f
            val tax = pack.taxReport
            c1.drawText(
                "Estimated Tax Liability: ${CurrencyFormatter.formatInrCompact(tax.totalEstimatedTaxLiability)} | Tax-Free LTCG Harvestable: ${CurrencyFormatter.formatInrCompact(tax.harvestableTaxFreeLtcg)} (${tax.taxRuleVersion})",
                36f,
                y,
                bodyPaint
            )
            y += 22f

            c1.drawText("KEY LABELED INSIGHTS", 36f, y, sectionPaint)
            y += 15f
            pack.insights.take(6).forEach { ins ->
                if (y < 800f) {
                    c1.drawText("[${ins.epistemicType.label}] ${ins.headline}", 36f, y, boldBodyPaint)
                    y += 12f
                    c1.drawText("   ${ins.detail}", 36f, y, mutedPaint)
                    y += 14f
                }
            }

            pdf.finishPage(page1)

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val pdfFile = File(exportDir, "Wealth_Report_Pack_$timestamp.pdf")
            FileOutputStream(pdfFile).use { out ->
                pdf.writeTo(out)
            }
            pdf.close()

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
