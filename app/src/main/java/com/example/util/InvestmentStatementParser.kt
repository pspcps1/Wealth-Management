package com.example.util

import android.content.Context
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipFile

enum class InvestmentStatementType(val displayName: String, val defaultCategoryId: String) {
    MUTUAL_FUNDS("Mutual Funds", "mutual_funds"),
    STOCKS("Stocks & ETFs", "indian_stocks"),
    AUTO_DETECT("Auto-Detect from File", "mutual_funds")
}

data class ParsedInvestmentHolding(
    val name: String,
    val categoryId: String,
    val subCategory: String = "",
    val amcOrIssuer: String = "",
    val identifier: String = "", // Folio No. or ISIN
    val units: Double = 0.0,
    val avgBuyPrice: Double = 0.0,
    val investedAmount: Double = 0.0,
    val currentValue: Double = 0.0,
    val pnl: Double = 0.0,
    val xirrPercent: Double? = null,
    val investmentDate: String = "",
    val costKnown: Boolean = true,
    val rateOnly: Boolean = false
)

data class ParsedInvestmentStatement(
    val investmentType: InvestmentStatementType,
    val investorName: String = "",
    val clientOrPan: String = "",
    val statementDate: String = "", // "YYYY-MM-DD"
    val targetSnapshotId: String = "", // "YYYY-MM"
    val totalInvested: Double = 0.0,
    val totalCurrentValue: Double = 0.0,
    val totalPnl: Double = 0.0,
    val totalXirr: Double? = null,
    val rawRowCount: Int = 0,
    val holdings: List<ParsedInvestmentHolding> = emptyList()
)

data class InvestmentImportResult(
    val success: Boolean,
    val message: String,
    val importedCount: Int = 0,
    val updatedCount: Int = 0,
    val snapshotId: String = "",
    val totalInvested: Double = 0.0,
    val totalValue: Double = 0.0
)

object InvestmentStatementParser {

    /**
     * Parses an input stream from an Excel (.xlsx) or CSV/TSV file.
     */
    fun parseStream(
        context: Context,
        inputStream: InputStream,
        fileName: String? = null,
        requestedType: InvestmentStatementType = InvestmentStatementType.AUTO_DETECT
    ): ParsedInvestmentStatement {
        // Check if stream is a zip archive (.xlsx has magic bytes 0x50, 0x4B)
        val tempFile = File.createTempFile("investment_stmt_", ".tmp", context.cacheDir)
        try {
            FileOutputStream(tempFile).use { out ->
                inputStream.copyTo(out)
            }

            val isZip = tempFile.length() >= 4 && checkIsZip(tempFile)
            val rows: List<List<String>> = if (isZip) {
                parseXlsxFile(tempFile)
            } else {
                parseCsvFile(tempFile)
            }

            return parseRows(rows, requestedType)
        } finally {
            tempFile.delete()
        }
    }

    /**
     * Parses raw CSV or TSV text.
     */
    fun parseText(
        text: String,
        requestedType: InvestmentStatementType = InvestmentStatementType.AUTO_DETECT
    ): ParsedInvestmentStatement {
        val rows = parseCsvText(text)
        return parseRows(rows, requestedType)
    }

    private fun checkIsZip(file: File): Boolean {
        return try {
            file.inputStream().use { stream ->
                val b1 = stream.read()
                val b2 = stream.read()
                b1 == 0x50 && b2 == 0x4B // 'P' 'K'
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Parses standard .xlsx Excel file using ZipFile and XmlPullParser without heavy dependencies.
     */
    private fun parseXlsxFile(file: File): List<List<String>> {
        val allRows = mutableListOf<List<String>>()
        try {
            ZipFile(file).use { zip ->
                // 1. Read Shared Strings (xl/sharedStrings.xml)
                val sharedStrings = mutableListOf<String>()
                val sstEntry = zip.getEntry("xl/sharedStrings.xml")
                if (sstEntry != null) {
                    zip.getInputStream(sstEntry).use { sstStream ->
                        val factory = XmlPullParserFactory.newInstance()
                        val parser = factory.newPullParser()
                        parser.setInput(sstStream, "UTF-8")

                        var eventType = parser.eventType
                        var insideSi = false
                        var insideT = false
                        var currentSiText = StringBuilder()

                        while (eventType != XmlPullParser.END_DOCUMENT) {
                            when (eventType) {
                                XmlPullParser.START_TAG -> {
                                    if (parser.name == "si") {
                                        insideSi = true
                                        currentSiText = StringBuilder()
                                    } else if (parser.name == "t") {
                                        insideT = true
                                    }
                                }
                                XmlPullParser.TEXT -> {
                                    if (insideSi && insideT) {
                                        currentSiText.append(parser.text)
                                    }
                                }
                                XmlPullParser.END_TAG -> {
                                    if (parser.name == "t") {
                                        insideT = false
                                    } else if (parser.name == "si") {
                                        insideSi = false
                                        sharedStrings.add(currentSiText.toString())
                                    }
                                }
                            }
                            eventType = parser.next()
                        }
                    }
                }

                // A numeric 0.5 means 50% only when the cell style actually formats it as a percentage.
                val percentStyles = mutableSetOf<Int>()
                zip.getEntry("xl/styles.xml")?.let { styles ->
                    zip.getInputStream(styles).use { input ->
                        val parser = XmlPullParserFactory.newInstance().newPullParser()
                        parser.setInput(input, "UTF-8")
                        val percentFormats = mutableSetOf("9", "10")
                        var cellStyles = false
                        var styleIndex = 0
                        while (parser.next() != XmlPullParser.END_DOCUMENT) {
                            if (parser.name == "cellXfs") cellStyles = parser.eventType == XmlPullParser.START_TAG
                            if (parser.eventType != XmlPullParser.START_TAG) continue
                            val format = parser.getAttributeValue(null, "numFmtId").orEmpty()
                            if (parser.name == "numFmt" && "%" in parser.getAttributeValue(null, "formatCode").orEmpty())
                                percentFormats.add(format)
                            if (cellStyles && parser.name == "xf") {
                                if (format in percentFormats) percentStyles.add(styleIndex)
                                styleIndex++
                            }
                        }
                    }
                }
                // 2. Read Primary Worksheet (xl/worksheets/sheet1.xml)
                val sheetEntry = zip.getEntry("xl/worksheets/sheet1.xml")
                    ?: zip.entries().asSequence().firstOrNull { it.name.startsWith("xl/worksheets/sheet") && it.name.endsWith(".xml") }

                if (sheetEntry != null) {
                    zip.getInputStream(sheetEntry).use { sheetStream ->
                        val factory = XmlPullParserFactory.newInstance()
                        val parser = factory.newPullParser()
                        parser.setInput(sheetStream, "UTF-8")

                        var eventType = parser.eventType
                        var currentRowCells = mutableMapOf<Int, String>()
                        var currentColIndex = 0
                        var currentCellType = ""
                        var isPercent = false
                        var insideV = false
                        var insideIs = false
                        var insideT = false
                        var inlineText = StringBuilder()

                        while (eventType != XmlPullParser.END_DOCUMENT) {
                            when (eventType) {
                                XmlPullParser.START_TAG -> {
                                    when (parser.name) {
                                        "row" -> {
                                            currentRowCells = mutableMapOf()
                                        }
                                        "c" -> {
                                            val rAttr = parser.getAttributeValue(null, "r") ?: ""
                                            currentColIndex = cellRefToColIndex(rAttr)
                                            isPercent = parser.getAttributeValue(null, "s")?.toIntOrNull() in percentStyles
                                            currentCellType = parser.getAttributeValue(null, "t") ?: ""
                                        }
                                        "v" -> insideV = true
                                        "is" -> {
                                            insideIs = true
                                            inlineText = StringBuilder()
                                        }
                                        "t" -> if (insideIs) insideT = true
                                    }
                                }
                                XmlPullParser.TEXT -> {
                                    if (insideV) {
                                        val text = parser.text
                                        val value = if (currentCellType == "s") {
                                            val idx = text.toIntOrNull()
                                            if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else text
                                        } else {
                                            text
                                        }
                                        currentRowCells[currentColIndex] = if (isPercent && currentCellType in listOf("", "n"))
                                            value.toBigDecimalOrNull()?.movePointRight(2)?.toPlainString()?.plus("%") ?: value
                                        else value
                                    } else if (insideIs && insideT) {
                                        inlineText.append(parser.text)
                                    }
                                }
                                XmlPullParser.END_TAG -> {
                                    when (parser.name) {
                                        "v" -> insideV = false
                                        "t" -> if (insideIs) insideT = false
                                        "is" -> {
                                            insideIs = false
                                            currentRowCells[currentColIndex] = inlineText.toString()
                                        }
                                        "row" -> {
                                            if (currentRowCells.isNotEmpty()) {
                                                val maxCol = currentRowCells.keys.maxOrNull() ?: 0
                                                val rowList = (0..maxCol).map { currentRowCells[it] ?: "" }
                                                allRows.add(rowList)
                                            } else {
                                                allRows.add(emptyList())
                                            }
                                        }
                                    }
                                }
                            }
                            eventType = parser.next()
                        }
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return allRows
    }

    private fun cellRefToColIndex(ref: String): Int {
        var colLetters = ""
        for (ch in ref) {
            if (ch.isLetter()) colLetters += ch.uppercaseChar()
            else break
        }
        if (colLetters.isEmpty()) return 0
        var col = 0
        for (ch in colLetters) {
            col = col * 26 + (ch - 'A' + 1)
        }
        return col - 1
    }

    private fun parseCsvFile(file: File): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        file.bufferedReader().use { reader ->
            reader.lineSequence().forEach { line ->
                if (line.isNotBlank()) {
                    rows.add(parseCsvRow(line))
                }
            }
        }
        return rows
    }

    private fun parseCsvText(text: String): List<List<String>> {
        return text.lines()
            .filter { it.isNotBlank() }
            .map { parseCsvRow(it) }
    }

    private fun parseCsvRow(line: String): List<String> {
        if (line.contains("\t")) {
            return line.split("\t").map { it.trim().trim('\"') }
        }
        val result = mutableListOf<String>()
        var cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (c == '\"') {
                if (inQuotes && i + 1 < line.length && line[i + 1] == '\"') {
                    cur.append('\"')
                    i++
                } else {
                    inQuotes = !inQuotes
                }
            } else if (c == ',' && !inQuotes) {
                result.add(cur.toString().trim())
                cur = StringBuilder()
            } else {
                cur.append(c)
            }
            i++
        }
        require(!inQuotes) { "Unclosed quote in CSV." }
        result.add(cur.toString().trim())
        return result
    }

    /**
     * Determines statement type and parses holdings.
     */
    fun parseRows(
        rows: List<List<String>>,
        requestedType: InvestmentStatementType = InvestmentStatementType.AUTO_DETECT
    ): ParsedInvestmentStatement {
        val detectedType = if (requestedType != InvestmentStatementType.AUTO_DETECT) {
            requestedType
        } else {
            detectStatementType(rows)
        }

        return when (detectedType) {
            InvestmentStatementType.STOCKS -> parseStockStatement(rows)
            else -> parseMutualFundStatement(rows)
        }
    }

    private fun detectStatementType(rows: List<List<String>>): InvestmentStatementType {
        for (row in rows.take(30)) {
            val joined = row.joinToString(" ").lowercase()
            if (joined.contains("scheme name") || joined.contains("folio") || joined.contains("fund name")) return InvestmentStatementType.MUTUAL_FUNDS
            if (joined.contains("symbol") || joined.contains("stock name") || joined.contains("isin") || joined.contains("unrealised p&l") || joined.contains("stocks as on")) {
                return InvestmentStatementType.STOCKS
            }
            if (joined.contains("scheme name") || joined.contains("amc") || joined.contains("folio no") || joined.contains("groww mutual fund")) {
                return InvestmentStatementType.MUTUAL_FUNDS
            }
        }
        return InvestmentStatementType.MUTUAL_FUNDS
    }

    /**
     * Parses Groww / standard Mutual Fund statement.
     */
    private fun parseMutualFundStatement(rows: List<List<String>>): ParsedInvestmentStatement {
        var investorName = ""
        var panNumber = ""
        var statementDate = ""
        var totalInvested = 0.0
        var totalCurrent = 0.0
        var totalPnl = 0.0
        var totalXirr: Double? = null

        // 1. Extract Personal Details and Summary from Top Rows
        for (i in 0 until minOf(rows.size, 25)) {
            val row = rows[i]
            for (j in row.indices) {
                val cell = row[j].trim()
                if (cell.equals("Name", ignoreCase = true) && investorName.isEmpty()) {
                    investorName = row.getOrNull(j + 1)?.trim() ?: ""
                }
                if (cell.equals("PAN", ignoreCase = true) && panNumber.isEmpty()) {
                    panNumber = row.getOrNull(j + 1)?.trim() ?: ""
                }
                if (cell.contains("HOLDINGS AS ON", ignoreCase = true) || cell.contains("Holdings as on", ignoreCase = true)) {
                    val extracted = extractDateFromText(cell)
                    if (extracted.isNotBlank()) statementDate = extracted
                }
            }

            // Check summary table (Total Investments, Current Portfolio Value, etc.)
            val joinedLower = row.joinToString(" ").lowercase()
            if (joinedLower.contains("total investments") && joinedLower.contains("current portfolio value")) {
                val nextRow = rows.getOrNull(i + 1)
                if (nextRow != null && nextRow.isNotEmpty()) {
                    totalInvested = cleanNumber(nextRow.getOrNull(0))
                    totalCurrent = cleanNumber(nextRow.getOrNull(1))
                    totalPnl = cleanNumber(nextRow.getOrNull(2))
                    totalXirr = cleanPercentage(nextRow.getOrNull(4))
                }
            }
        }

        // 2. Locate Holdings Table Header
        var headerRowIndex = -1
        for (i in rows.indices) {
            val row = rows[i]
            if (row.any { it.contains("Scheme Name", ignoreCase = true) || it.contains("fund name", true) || it.equals("Scheme", ignoreCase = true) }) {
                headerRowIndex = i
                break
            }
        }

        val holdings = mutableListOf<ParsedInvestmentHolding>()

        if (headerRowIndex != -1) {
            val headerRow = rows[headerRowIndex].map { it.trim().lowercase() }
            val schemeCol = headerRow.indexOfFirst { it.contains("scheme") || it.contains("fund name") || it.contains("security") || it.contains("description") }
            val amcCol = headerRow.indexOfFirst { it.contains("amc") || it.contains("fund house") }
            val catCol = headerRow.indexOfFirst { it.equals("category") }
            val subCatCol = headerRow.indexOfFirst { it.contains("sub-category") || it.contains("sub category") || it.contains("asset class") }
            val folioCol = headerRow.indexOfFirst { it.contains("folio") || it.contains("account no") }
            val unitsCol = headerRow.indexOfFirst { it.contains("units") || it.contains("unit balance") || it.contains("qty") || it.contains("quantity") || it.contains("balance") }
            val navCol = headerRow.indexOfFirst { it.contains("nav") || it.contains("rate") || (it.contains("price") && !it.contains("buy")) }
            val investedCol = headerRow.indexOfFirst {
                it.contains("invested") || it.contains("cost value") || it.contains("purchase cost") ||
                it.contains("cost") || it.contains("buy val") || it.contains("amount invested") || it.contains("total cost")
            }
            val currentValCol = headerRow.indexOfFirst {
                it.contains("current value") || it.contains("market value") || it.contains("mkt value") ||
                it.contains("mkt. value") || it.contains("valuation") || it.contains("present value") ||
                it.contains("closing value") || it.contains("cur val") || it.contains("cur. val") ||
                it.contains("latest value") || it.contains("holding value") || it.contains("portfolio value") ||
                (it.contains("current") && !it.contains("nav") && !it.contains("price")) ||
                it == "value" || it == "amount"
            }
            val returnsCol = headerRow.indexOfFirst { it.contains("returns") || it.contains("profit") || it.contains("gain") || it.contains("p&l") || it.contains("pnl") || it.contains("unrealised") }
            val xirrCol = headerRow.indexOfFirst { it.contains("xirr") }

            for (r in (headerRowIndex + 1) until rows.size) {
                val row = rows[r]
                val schemeName = row.getOrNull(schemeCol)?.trim() ?: ""
                if (schemeName.isBlank() || schemeName.equals("Total", ignoreCase = true) || schemeName.startsWith("Holdings as on", ignoreCase = true)) {
                    continue
                }

                val amc = if (amcCol >= 0) row.getOrNull(amcCol)?.trim() ?: "" else ""
                val subCategory = if (subCatCol >= 0) row.getOrNull(subCatCol)?.trim() ?: "" else ""
                val folioNo = if (folioCol >= 0) row.getOrNull(folioCol)?.trim() ?: "" else ""
                val units = if (unitsCol >= 0) cleanNumber(row.getOrNull(unitsCol)) else 0.0
                val nav = if (navCol >= 0) cleanNumber(row.getOrNull(navCol)) else 0.0
                if (schemeName.lowercase().trimEnd(':') in setOf("grand total", "total", "sub total", "subtotal")) continue
                val rawRate = row.getOrNull(xirrCol)?.trim()
                val xirr = cleanPercentage(rawRate)
                require(rawRate.isNullOrBlank() || rawRate.uppercase() in setOf("-", "--", "N/A", "NA") ||
                    (xirr != null && xirr.isFinite() && xirr >= -100)) { "Invalid XIRR in row ${r + 1}." }
                if (xirrCol >= 0 && currentValCol < 0 && investedCol < 0 && navCol < 0) {
                    require(xirr != null) { "Missing XIRR in row ${r + 1}." }
                    holdings.add(ParsedInvestmentHolding(schemeName, "mutual_funds", identifier = folioNo,
                        xirrPercent = xirr, rateOnly = true))
                    continue
                }
                val amounts = amounts(row, investedCol, currentValCol, returnsCol, units, 0.0, nav, r + 1, headerRow)
                val invested = amounts.first ?: amounts.second
                val currentVal = amounts.second
                val pnl = currentVal - invested


                holdings.add(
                    ParsedInvestmentHolding(
                        name = schemeName,
                        categoryId = "mutual_funds",
                        subCategory = subCategory,
                        amcOrIssuer = amc,
                        identifier = folioNo,
                        units = units,
                        investedAmount = invested,
                        currentValue = currentVal,
                        pnl = pnl,
                        xirrPercent = xirr,
                        costKnown = amounts.first != null
                    )
                )
            }
        }

        // Compute aggregates if summary row wasn't present
        if (holdings.isNotEmpty()) {
            totalInvested = holdings.sumOf { it.investedAmount }
            totalCurrent = holdings.sumOf { it.currentValue }
            totalPnl = holdings.sumOf { it.pnl }
        }

        val snapshotId = computeSnapshotId(statementDate)

        return ParsedInvestmentStatement(
            investmentType = InvestmentStatementType.MUTUAL_FUNDS,
            investorName = investorName,
            clientOrPan = panNumber,
            statementDate = statementDate,
            targetSnapshotId = snapshotId,
            totalInvested = totalInvested,
            totalCurrentValue = totalCurrent,
            totalPnl = totalPnl,
            totalXirr = totalXirr,
            rawRowCount = rows.size,
            holdings = holdings
        )
    }

    /**
     * Parses Groww / standard Stock & ETF holdings statement.
     */
    private fun parseStockStatement(rows: List<List<String>>): ParsedInvestmentStatement {
        var investorName = ""
        var clientCode = ""
        var statementDate = ""
        var totalInvested = 0.0
        var totalCurrent = 0.0
        var totalPnl = 0.0

        // 1. Extract Top Metadata
        for (i in 0 until minOf(rows.size, 15)) {
            val row = rows[i]
            for (j in row.indices) {
                val cell = row[j].trim()
                if (cell.equals("Name", ignoreCase = true) && investorName.isEmpty()) {
                    investorName = row.getOrNull(j + 1)?.trim() ?: ""
                }
                if (cell.contains("Unique Client Code", ignoreCase = true) && clientCode.isEmpty()) {
                    clientCode = row.getOrNull(j + 1)?.trim() ?: ""
                }
                if (cell.contains("stocks as on", ignoreCase = true) || cell.contains("as on", ignoreCase = true)) {
                    val extracted = extractDateFromText(cell)
                    if (extracted.isNotBlank()) statementDate = extracted
                }
                if (cell.equals("Invested Value", ignoreCase = true)) {
                    totalInvested = cleanNumber(row.getOrNull(j + 1))
                }
                if (cell.equals("Closing Value", ignoreCase = true)) {
                    totalCurrent = cleanNumber(row.getOrNull(j + 1))
                }
                if (cell.equals("Unrealised P&L", ignoreCase = true)) {
                    totalPnl = cleanNumber(row.getOrNull(j + 1))
                }
            }
        }

        // 2. Locate Table Header
        var headerRowIndex = -1
        for (i in rows.indices) {
            val row = rows[i]
            if (row.any { it.contains("Stock Name", ignoreCase = true) || it.contains("symbol", true) || it.contains("ISIN", ignoreCase = true) }) {
                headerRowIndex = i
                break
            }
        }

        val holdings = mutableListOf<ParsedInvestmentHolding>()

        if (headerRowIndex != -1) {
            val headerRow = rows[headerRowIndex].map { it.trim().lowercase() }
            val stockCol = headerRow.indexOfFirst { it.contains("stock") || it.contains("symbol") || it.contains("company") || it.contains("instrument") || it.contains("security") }
            val isinCol = headerRow.indexOfFirst { it.contains("isin") }
            val qtyCol = headerRow.indexOfFirst { it.contains("quantity") || it.contains("qty") || it.contains("shares") || it.contains("units") }
            val avgBuyCol = headerRow.indexOfFirst { it.contains("avg. price") || it.contains("average price") || it.contains("average buy") || it.contains("avg buy") || it.contains("avg. cost") || it.contains("buy avg") || it.contains("buy price") }
            val buyValCol = headerRow.indexOfFirst { it.contains("buy value") || it.contains("invested") || it.contains("cost value") || it.contains("total cost") || it.contains("amount invested") }
            val closingPriceCol = headerRow.indexOfFirst { it.contains("ltp") || it.contains("cmp") || it.contains("closing price") || it.contains("market price") || it.contains("last price") || it.contains("rate") }
            val closingValCol = headerRow.indexOfFirst {
                it.contains("cur. val") || it.contains("cur val") || it.contains("current value") ||
                it.contains("market value") || it.contains("mkt value") || it.contains("mkt. value") ||
                it.contains("closing value") || it.contains("present value") || it.contains("valuation") ||
                it.contains("total value") || (it.contains("current") && !it.contains("price")) ||
                it == "value" || it == "amount"
            }
            val pnlCol = headerRow.indexOfFirst { it.contains("unrealised") || it.contains("p&l") || it.contains("profit") || it.contains("gain") || it.contains("pnl") }

            for (r in (headerRowIndex + 1) until rows.size) {
                val row = rows[r]
                val stockName = row.getOrNull(stockCol)?.trim() ?: ""
                if (stockName.isBlank() || stockName.equals("Total", ignoreCase = true) || stockName.contains("statement", ignoreCase = true)) {
                    continue
                }

                val isin = if (isinCol >= 0) row.getOrNull(isinCol)?.trim() ?: "" else ""
                val qty = if (qtyCol >= 0) cleanNumber(row.getOrNull(qtyCol)) else 0.0
                val avgBuy = if (avgBuyCol >= 0) cleanNumber(row.getOrNull(avgBuyCol)) else 0.0
                if (stockName.lowercase().trimEnd(':') in setOf("grand total", "total", "sub total", "subtotal")) continue
                val amounts = amounts(row, buyValCol, closingValCol, pnlCol, qty, avgBuy, cleanNumber(row.getOrNull(closingPriceCol)), r + 1, headerRow)
                val invested = amounts.first ?: amounts.second
                val currentVal = amounts.second
                val pnl = currentVal - invested

                holdings.add(
                    ParsedInvestmentHolding(
                        name = stockName,
                        categoryId = "indian_stocks",
                        amcOrIssuer = if (stockName.contains("-")) stockName.substringBefore("-").trim() else "",
                        identifier = isin,
                        units = qty,
                        avgBuyPrice = avgBuy,
                        investedAmount = invested,
                        currentValue = currentVal,
                        pnl = pnl,
                        costKnown = amounts.first != null
                    )
                )
            }
        }

        if (holdings.isNotEmpty()) {
            totalInvested = holdings.sumOf { it.investedAmount }
            totalCurrent = holdings.sumOf { it.currentValue }
            totalPnl = holdings.sumOf { it.pnl }
        }

        val snapshotId = computeSnapshotId(statementDate)

        return ParsedInvestmentStatement(
            investmentType = InvestmentStatementType.STOCKS,
            investorName = investorName,
            clientOrPan = clientCode,
            statementDate = statementDate,
            targetSnapshotId = snapshotId,
            totalInvested = totalInvested,
            totalCurrentValue = totalCurrent,
            totalPnl = totalPnl,
            rawRowCount = rows.size,
            holdings = holdings
        )
    }

    private fun extractDateFromText(text: String): String {
        // Match YYYY-MM-DD
        val ymd = Regex("""(\d{4})[-/](\d{1,2})[-/](\d{1,2})""").find(text)
        if (ymd != null) {
            val (y, m, d) = ymd.destructured
            return "$y-${m.padStart(2, '0')}-${d.padStart(2, '0')}"
        }
        // Match DD-MM-YYYY
        val dmy = Regex("""(\d{1,2})[-/](\d{1,2})[-/](\d{4})""").find(text)
        if (dmy != null) {
            val (d, m, y) = dmy.destructured
            return "$y-${m.padStart(2, '0')}-${d.padStart(2, '0')}"
        }
        return ""
    }

    private fun computeSnapshotId(dateStr: String): String {
        if (dateStr.length >= 7 && dateStr.contains("-")) {
            val parts = dateStr.split("-")
            if (parts.size >= 2) {
                return "${parts[0]}-${parts[1].padStart(2, '0')}"
            }
        }
        return SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
    }

    private fun amounts(
        row: List<String>, cost: Int, market: Int, pnl: Int, qty: Double, avg: Double,
        price: Double, line: Int, header: List<String>
    ): Pair<Double?, Double> {
        fun read(col: Int): Double? {
            val raw = row.getOrNull(col)?.trim() ?: return null
            if (raw.isBlank() || raw in listOf("-", "N/A", "--")) return null
            val number = raw.replace(",", "").replace("₹", "").replace("INR", "", true).trim()
                .replace("(", "-").replace(")", "").toDoubleOrNull()
            return requireNotNull(number?.takeIf { it.isFinite() }) { "Check the amount in row $line." }
        }
        val paid = read(cost) ?: (qty * avg).takeIf { it > 0 }
        val value = read(market) ?: (qty * price).takeIf { it > 0 }
        val change = if ((paid == null || value == null) && pnl >= 0 && "%" !in header[pnl] &&
            row.getOrNull(pnl)?.contains('%') == false) read(pnl) else null
        val closing = value ?: if (paid != null && change != null) paid + change else null
        require(closing != null && closing.isFinite() && closing >= 0) { "Missing or invalid current value in row $line." }
        return (paid ?: change?.let { closing - it }) to closing
    }

    fun cleanNumber(value: String?): Double {
        if (value == null) return 0.0
        val clean = value.replace(",", "").replace("₹", "").replace("$", "").trim()
        return clean.toDoubleOrNull() ?: 0.0
    }

    fun cleanPercentage(value: String?): Double? {
        if (value == null || value.equals("N/A", ignoreCase = true) || value.isBlank()) return null
        val clean = value.replace("%", "").replace(",", "").trim()
        return clean.toDoubleOrNull()
    }
}
