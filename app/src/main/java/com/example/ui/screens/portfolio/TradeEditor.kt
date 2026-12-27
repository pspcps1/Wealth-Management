package com.example.ui.screens.portfolio

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.*
import com.example.ui.components.CurrencyFormatter
import java.time.LocalDate

@Composable
internal fun TradeEditor(vm: PortfolioViewModel, holding: AssetWithHolding, month: String, close: () -> Unit) {
    val asset = holding.asset
    val entries = remember { mutableStateListOf<InvestmentTrade>() }
    var ready by remember { mutableStateOf(false) }
    var date by remember { mutableStateOf("$month-01") }
    var amount by remember { mutableStateOf("") }
    var value by remember { mutableStateOf(holding.currentValue.toString()) }
    var cost by remember { mutableStateOf(holding.investedAmount.toString()) }
    var error by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(asset.id, month) {
        entries.addAll(vm.trades(asset.id, month))
        ready = true
    }
    AlertDialog(onDismissRequest = close, title = { Text("Transactions · $month") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(asset.name, style = MaterialTheme.typography.titleMedium)
            Text("Enter all buys and redemptions for this month. Saving replaces its flow totals. Leave an earlier opening purchase in asset details.", style = MaterialTheme.typography.bodySmall)
            holding.performance?.capital?.let {
                Text("Recorded in / out   ${CurrencyFormatter.formatInr(it.added)} / ${CurrencyFormatter.formatInr(it.removed)}")
            }
            entries.forEachIndexed { index, trade ->
                TextButton({ entries.removeAt(index) }) { Text("${trade.date}   ${CurrencyFormatter.formatInr(trade.amount)}   ×") }
            }
            OutlinedTextField(date, { date = it }, label = { Text("Date (YYYY-MM-DD)") }, singleLine = true)
            OutlinedTextField(amount, { amount = it }, label = { Text("Amount (₹)") }, singleLine = true)
            val d = runCatching { LocalDate.parse(date) }.getOrNull()
            val n = amount.toDoubleOrNull()
            val valid = ready && date.startsWith(month) && date >= asset.investmentDate &&
                d != null && d <= LocalDate.now() && n != null && n in 0.01..1e12
            Row {
                listOf("Buy / SIP", "Redeem").forEachIndexed { index, label ->
                    TextButton({
                        entries.add(InvestmentTrade(assetId = asset.id, date = date, amount = n!! * if (index == 0) 1 else -1))
                        amount = ""
                    }, enabled = valid) { Text(label) }
                }
            }
            OutlinedTextField(value, { value = it }, label = { Text("Closing value (₹)") }, singleLine = true)
            OutlinedTextField(cost, { cost = it }, label = { Text("Remaining cost (₹)") }, singleLine = true)
            if (error) Text("Could not save. Check the statement and trade dates.", color = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = {
        val closing = value.toDoubleOrNull()
        val basis = cost.toDoubleOrNull()
        Button({
            saving = true
            vm.record(AssetMonthlyValueEntity(asset.id, month, closing!!, basis!!), entries.toList()) {
                if (it) close() else { saving = false; error = true }
            }
        }, enabled = ready && !saving && amount.isBlank() && closing != null && basis != null &&
            closing in 0.0..1e15 && basis in 0.0..1e15 && entries.isNotEmpty()) { Text("Save month") }
    }, dismissButton = { TextButton(close) { Text("Cancel") } })
}
