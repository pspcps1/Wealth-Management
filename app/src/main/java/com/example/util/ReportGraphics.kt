package com.example.util

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import com.example.domain.model.*
import com.example.ui.components.CurrencyFormatter
import java.io.OutputStream
import java.util.Locale
import kotlin.math.abs

/** Vector charts with matching numeric labels, including on monochrome printers. */
internal object ReportGraphics {
    private val navy = Color.rgb(19, 37, 64)
    private val teal = Color.rgb(8, 127, 117)
    private val red = Color.rgb(189, 65, 73)
    private val slate = Color.rgb(83, 108, 145)
    private val pale = Color.rgb(237, 242, 248)
    private fun money(amount: Double) = CurrencyFormatter.formatInr(amount)
    private fun ink(amount: Double) = if (amount < 0) red else teal
    private fun paint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    fun writePdf(pack: ComprehensiveAnalyticsPack, output: OutputStream) {
        check(!CurrencyFormatter.isMasked)
        val charts = ReportVisuals(pack)
        val pdf = PdfDocument()
        try {
            var number = 0
            fun page(content: Canvas.() -> Unit) {
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, ++number).create())
                try {
                    page.canvas.apply {
                        drawColor(Color.WHITE)
                        content()
                        line(808f)
                        label("${pack.investmentCategory ?: "PRIVATE"}     /     ${pack.activeSnapshotLabel}     /     INR", 34f, 825f, 9f, slate)
                        label("0$number", 559f, 825f, 9f, navy, right = true)
                    }
                } finally { pdf.finishPage(page) }
            }
            page { overview(pack, charts) }
            page { details(pack, charts) }
            pack.portfolioReport.allHoldingsPerformance.chunked(20).forEach { rows ->
                page { holdings(rows, pack.activeSnapshotLabel) }
            }
            pdf.writeTo(output)
        } finally { pdf.close() }
    }

    private fun Canvas.label(text: String, x: Float, y: Float, size: Float = 11f, color: Int = navy,
                             bold: Boolean = false, width: Float = 525f, right: Boolean = false) {
        val p = paint(color).apply {
            textSize = size
            isFakeBoldText = bold
            if (right) textAlign = Paint.Align.RIGHT
        }
        val clean = text.replace('\n', ' ')
        val fitted = if (p.measureText(clean) <= width) clean else
            clean.take(p.breakText(clean, true, width - p.measureText("…"), null)) + "…"
        drawText(fitted, x, y, p)
    }

    private fun Canvas.line(y: Float) = drawRect(34f, y, 560f, y + 1, paint(pale))

    private fun Canvas.overview(pack: ComprehensiveAnalyticsPack, charts: ReportVisuals) {
        val perf = pack.portfolioReport.performance
        val flow = pack.cashFlowReport
        drawRect(0f, 0f, 595f, 154f, paint(navy))
        label("${pack.investmentCategory ?: "PORTFOLIO"}    /    ${pack.activeSnapshotLabel.uppercase(Locale.US)}", 34f, 35f, 11f, Color.CYAN, true)
        label(money(perf.currentPortfolioValue), 34f, 78f, 31f, Color.WHITE, true)
        listOf("Investment cost" to perf.investedCapital, "Unrealised gain or loss" to perf.unrealizedGain,
            "Total assets" to pack.netWorthReport.totalAssets).forEachIndexed { i, (name, value) ->
            val x = 34f + i * 181f
            label(name, x, 108f, 10f, pale)
            label(money(value), x, 130f, 15f, Color.WHITE, true, 168f)
        }
        label("01    Investment mix", 34f, 188f, 15f, navy, true)
        if (charts.allocation.isEmpty()) label("No investment balances", 34f, 230f, color = slate)
        var angle = -90f
        charts.allocation.forEachIndexed { index, item ->
            val color = Color.parseColor(item.colorHex)
            val sweep = (item.percentage * 3.6).toFloat()
            drawArc(RectF(55f, 219f, 177f, 341f), angle, sweep, false,
                paint(color).apply { style = Paint.Style.STROKE; strokeWidth = 22f })
            angle += sweep
            val y = 231f + index * 26f
            drawCircle(224f, y - 4, 5f, paint(color))
            label(item.label, 238f, y, width = 147f)
            label(item.shareLabel(), 442f, y, 11f, slate, right = true)
            label(money(item.amount), 560f, y, 11f, navy, true, 110f, true)
        }
        line(374f)
        label("02    Value vs cost", 34f, 404f, 15f, navy, true)
        label("VALUE", 444f, 404f, 10f, teal, true)
        label("COST", 518f, 404f, 10f, slate, true)
        if (charts.history.isEmpty()) label("No saved statements", 34f, 459f, color = slate)
        charts.history.forEachIndexed { index, item ->
            val x = 78f + 87f * index
            drawRect(x - 20, 522f - 98f * item.portfolioValue.fractionOf(charts.peak), x - 2, 522f, paint(teal))
            drawRect(x + 2, 522f - 98f * item.investedValue.fractionOf(charts.peak), x + 20, 522f, paint(slate))
            label(item.shortMonth(), x - 17, 539f, 10f, navy, true)
            label(money(item.portfolioValue), x + 33, 555f, 9f, teal, width = 78f, right = true)
            label(money(item.investedValue), x + 33, 569f, 9f, slate, width = 78f, right = true)
        }
        line(588f)
        label("03    Cash flow  /  ${pack.activeSnapshotLabel}", 34f, 617f, 15f, navy, true)
        charts.cash.forEachIndexed { i, item ->
            val y = 646f + i * 26f
            label(item.label, 34f, y)
            val amount = item.amount
            if (amount != null) {
                drawRect(168f, y - 8, 433f, y + 1, paint(pale))
                drawRect(168f, y - 8, 168f + 265f * amount.fractionOf(charts.maxCash), y + 1, paint(Color.parseColor(item.color)))
            }
            label(amount?.let { money(it) } ?: item.missing, 560f, y, 11f, navy, true, 119f, true)
        }
        label("Gross receipts  ${money(flow.grossReceipts)}      TDS  ${money(flow.withholding)}      Principal returned  ${money(flow.principalReturned)}", 34f, 757f, 10f, slate)
        label("Scheduled interest after TDS  ${money(flow.scheduledInterest)}     /     Only receipts count as income.", 34f, 780f, 10f, slate)
    }

    private fun Canvas.details(pack: ComprehensiveAnalyticsPack, charts: ReportVisuals) {
        label("Return drivers", 34f, 56f, 23f, navy, true)
        label("Largest unrealised losses and gains since cost", 34f, 80f, color = slate)
        if (charts.drivers.isEmpty()) label("No gains or losses to rank", 34f, 123f, color = slate)
        charts.drivers.forEachIndexed { index, row ->
            val y = 121f + index * 33f
            val gain = row.unrealizedGain
            label(row.asset.name, 34f, y, width = 175f)
            drawRect(218f, y - 8, 442f, y + 1, paint(pale))
            val end = 330f + (if (gain < 0) -112 else 112) * abs(gain).fractionOf(charts.maxImpact)
            drawRect(minOf(end, 330f), y - 8, maxOf(end, 330f), y + 1, paint(ink(gain)))
            drawLine(330f, y - 12, 330f, y + 5, paint(slate))
            label(money(gain), 560f, y, 11f, ink(gain), true, 108f, true)
        }
        line(315f)
        label("Balance sheet", 34f, 352f, 17f, navy, true)
        var y = 385f
        fun row(name: String, value: String) {
            label(name, 34f, y, width = 340f)
            label(value, 560f, y, 11f, navy, true, 180f, true)
            y += 27f
        }
        if (pack.investmentCategory != null) {
            val performance = pack.portfolioReport.performance
            row("Value", money(performance.currentPortfolioValue))
            row("Cost", money(performance.investedCapital))
            row("XIRR", performance.xirrPercent?.let { "%.2f%% p.a.".format(it) } ?: "Unavailable")
            val selected = pack.performanceByCategory.firstOrNull()
            row("One month", selected?.monthly?.let { "%.2f%%".format(it) } ?: "Unavailable")
            row("Twelve months", selected?.annual?.let { "%.2f%%".format(it) } ?: "Unavailable")
            line(554f)
            label("Forecast at 8% per year", 34f, 588f, 17f, navy, true)
            y = 621f
            pack.plan?.let { plan ->
                for (years in listOf(2, 5, 10)) {
                    val end = plan.project(years, 8.0).last()
                    row("$years years   /   Stop ${money(end.existing)}", "Continue ${money(end.value)}")
                }
            }
            label("Stop assumes no deposits. Continue includes scheduled month-end deposits.", 34f, 755f, 10f, slate)
            return
        }
        with(pack.netWorthReport) {
            row("Total assets", money(totalAssets))
            row("Loans and card dues", money(totalLiabilities))
            row("Net worth", money(trueNetWorth))
        }
        if (pack.hasOpeningBalance) {
            with(pack.netWorthAttribution) {
                row("Change since ${pack.comparisonSnapshotLabel}", money(totalNetWorthChange))
                row("Net deposits and savings", money(capitalAndSavingsContribution))
                row("Remaining change in value", money(marketMovementContribution))
            }
        } else row("Change in net worth", "No earlier statement")
        line(554f)
        label("Liquidity, cover and tax", 34f, 588f, 17f, navy, true)
        y = 621f
        row("Eligible liquid assets", money(pack.liquidityReport.emergencyReport.eligibleLiquidAssets))
        row("Life cover", money(pack.protectionReport.totalLifeCover))
        row("Health cover", money(pack.protectionReport.totalHealthCover))
        row("Annual insurance premiums", money(pack.protectionReport.annualPremiumOutflow))
        row("Illustrative tax on selling eligible equity", money(pack.taxReport.totalEstimatedTaxLiability))
        label("The equity estimate only includes qualifying dated holdings. Salary tax is separate.", 34f, 773f, 10f, slate)
    }

    private fun Canvas.holdings(rows: List<HoldingPerformanceItem>, month: String) {
        label("Holdings   /   $month", 34f, 52f, 21f, navy, true)
        label("Investment", 34f, 88f, 10f, slate, true)
        listOf("Cost", "Value", "Gain or loss", "Return").forEachIndexed { i, title ->
            label(title, listOf(286f, 386f, 486f, 560f)[i], 88f, 10f, slate, true, right = true)
        }
        rows.forEachIndexed { index, h ->
            val y = 116f + index * 35f
            line(y - 16)
            label(h.asset.name, 34f, y, 10f, navy, true, 151f)
            label(h.categoryName, 34f, y + 11, 9f, slate, width = 151f)
            label(money(h.investedCapital), 286f, y, 10f, navy, width = 95f, right = true)
            label(money(h.currentValue), 386f, y, 10f, navy, width = 95f, right = true)
            label(money(h.unrealizedGain), 486f, y, 10f, ink(h.unrealizedGain), true, 95f, true)
            label(String.format(Locale.US, "%.1f%%", h.roiPercent), 560f, y, 10f, ink(h.unrealizedGain), true, 70f, true)
        }
    }
}
