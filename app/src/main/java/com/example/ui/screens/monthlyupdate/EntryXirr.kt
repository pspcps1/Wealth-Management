package com.example.ui.screens.monthlyupdate

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.*
import com.example.domain.finance.*
import java.time.LocalDate
import java.time.YearMonth

/** Substitute the draft close for this month, never append it to the saved close. */
data class EntryHistory(
    val previous: List<AssetMonthlyValueEntity> = emptyList(),
    val receipts: List<IncomeReceipt> = emptyList(),
    val trades: List<InvestmentTrade> = emptyList()
) {
    fun preview(asset: AssetEntity, row: AssetMonthlyValueEntity): AssetXirrSummary =
        XirrEngine.calculateAssetXirr(asset, previous + row, emptyList(), row.value,
            row.snapshotId, receipts, trades)
}

@Composable
internal fun EntryXirr(asset: AssetEntity, month: String, history: EntryHistory,
                       row: AssetMonthlyValueEntity?, statement: (() -> Unit)? = null, edit: (() -> Unit)? = null) {
    val summary = remember(asset, month, row, history) {
        row?.let { history.preview(asset, it) }
    }
    val close = minOf(YearMonth.parse(month).atEndOfMonth(), LocalDate.now())
    Surface(Modifier.fillMaxWidth().testTag("entry_xirr_${asset.id}"),
        color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val rate = summary?.xirrPercentage
            val supplied = row?.statementXirr
            if (row != null && supplied != null) {
                Text(statementReturnLabel(row.investedAmount, row.value, supplied, statementClose(month, row.statementAsOf)),
                    color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.SemiBold)
                Text("Equivalent single purchase. The first SIP may have been earlier.", style = MaterialTheme.typography.bodySmall)
                if (asset.investmentDate.isNotBlank()) Text("Recorded start · ${asset.investmentDate}", style = MaterialTheme.typography.bodySmall)
            }
            if (rate != null || supplied == null) {
                Text(if (rate == null) "XIRR  —" else "Dated XIRR  %.2f%% p.a.".format(rate),
                    color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
                Text(when {
                    summary == null -> "Enter a statement XIRR or the actual purchase date and amounts."
                    rate == null -> summary.message
                    else -> "Annualised through $close · ${summary.holdingPeriodFormatted}"
                }, style = MaterialTheme.typography.bodySmall)
            }
            if (statement != null) TextButton(statement, Modifier.fillMaxWidth().testTag("statement_rate_${asset.id}")) {
                Text(if (supplied == null) "Enter statement XIRR (%)" else "Edit statement XIRR (%)")
            }
            if (edit != null) {
                OutlinedButton(edit, Modifier.fillMaxWidth().testTag("entry_trades_${asset.id}")) {
                    Text("SIPs, purchases & redemptions")
                }
            } else if (supplied == null) Text("For multiple purchases, save the opening investment first. Add each month’s dated transactions in Entry.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
