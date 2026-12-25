package com.example.util

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.time.Month
import java.time.YearMonth
import java.util.Locale

data class SlipDraft(
    val month: String?, val gross: Double?, val tds: Double?, val pf: Double?,
    val takeHome: Double?, val meal: Double?
)

object PaySlipReader {
    fun read(context: Context, uri: Uri, password: String): SlipDraft {
        PDFBoxResourceLoader.init(context.applicationContext)
        val text = requireNotNull(context.contentResolver.openInputStream(uri)).use { stream ->
            PDDocument.load(stream, password).use { doc ->
                require(doc.numberOfPages in 1..12)
                PDFTextStripper().apply { sortByPosition = true }.getText(doc)
            }
        }
        require(text.isNotBlank()) { "No selectable text" }
        return parse(text)
    }

    fun parse(text: String): SlipDraft {
        val lines = text.lowercase(Locale.ENGLISH).lines().map { it.replace(Regex("""\s+"""), " ") }
        // Match the first amount next to a recognised label. Ignore annual/YTD and employer fields.
        fun amount(labels: String): Double? {
            val field = Regex("""\b(?:$labels)(?=\s|[:=₹-]|$)(?: \(?(?:monthly|rs\.?|inr|₹)\)?)?\s*[:=-]?\s*(?:₹|rs\.?|inr)?\s*([0-9][\d,]*(?:\.\d{1,2})?)(?![\d.])""")
            return lines.filterNot { "ytd" in it || "year to date" in it || "annual" in it }
                .mapNotNull { line ->
                    val match = field.find(line) ?: return@mapNotNull null
                    if (line.take(match.range.first).trimEnd().endsWith("employer")) return@mapNotNull null
                    match.groupValues[1].replace(",", "").toDoubleOrNull()?.takeIf { it.isFinite() }
                }.distinct().singleOrNull()
        }
        val header = lines.filter { "month" in it || "pay period" in it || "slip" in it || "salary for" in it }.joinToString(" ")
        val match = Regex("""\b([a-z]{3,9}|\d{1,2})[ /,-]+(20\d\d)\b""").findAll(header)
            .mapNotNull {
                val token = it.groupValues[1]
                val m = token.toIntOrNull() ?: Month.values().find { month ->
                    month.name.startsWith(token, true)
                }?.value
                if (m != null && m in 1..12) YearMonth.of(it.groupValues[2].toInt(), m).toString() else null
            }.distinct().singleOrNull()
        return SlipDraft(match, amount("gross (?:salary|pay|earnings|income)|total earnings|gross"),
            amount("income tax(?: \\(tds\\))?|tds(?: on salary)?|tax deducted"),
            amount("(?:employee |ee )?(?:pf|epf|provident fund)(?: contribution)?"),
            amount("net pay(?:able)?|net salary|take home(?: pay)?"), amount("meal (?:card|allowance|coupon|voucher)|food coupon"))
    }
}
