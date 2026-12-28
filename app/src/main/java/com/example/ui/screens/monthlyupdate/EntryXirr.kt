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
                       row: AssetMonthlyValueEntity?, edit: (() -> Unit)? = null) {
    val summary = remember(asset, month, row, history) {
        row?.let { history.preview(asset, it) }
    }
    val close = minOf(YearMonth.parse(month).atEndOfMonth(), LocalDate.now())
    Surface(Modifier.fillMaxWidth().testTag("entry_xirr_${asset.id}"),
        color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val rate = summary?.xirrPercentage
            Text(if (rate == null) "XIRR  —" else "XIRR  %.2f%% p.a.".format(rate),
                color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
            Text(when {
                summary == null -> "Enter a purchase date, cost and closing value."
                rate == null -> summary.message
                else -> "Annualised through $close · ${summary.holdingPeriodFormatted}"
            }, style = MaterialTheme.typography.bodySmall)
            if (edit != null) {
                OutlinedButton(edit, Modifier.fillMaxWidth().testTag("entry_trades_${asset.id}")) {
                    Text("SIPs, purchases & redemptions")
                }
            } else Text("For multiple purchases, save the opening investment first. Add each month’s dated transactions in Entry.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
