package com.example.ui.screens.portfolio

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.entity.*
import com.example.ui.components.CurrencyFormatter
import com.example.ui.components.DateFieldWithPicker
import java.time.LocalDate

@Composable
internal fun TradeEditor(vm: PortfolioViewModel, holding: AssetWithHolding, month: String, close: () -> Unit) {
    TradeEditor(holding.asset, month, holding.currentValue, holding.investedAmount,
        holding.performance?.capital?.added, holding.performance?.capital?.removed,
        vm::trades, vm::record, close)
}

@Composable
internal fun TradeEditor(
    asset: AssetEntity, month: String, currentValue: Double, investedAmount: Double,
    added: Double?, removed: Double?,
    load: suspend (Long, String) -> List<InvestmentTrade>,
    save: (AssetMonthlyValueEntity, List<InvestmentTrade>, (Boolean) -> Unit) -> Unit,
    close: () -> Unit
) {
    val entries = remember { mutableStateListOf<InvestmentTrade>() }
    var ready by remember { mutableStateOf(false) }
    var date by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var value by remember { mutableStateOf(currentValue.toString()) }
    var cost by remember { mutableStateOf(investedAmount.toString()) }
    var error by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(asset.id, month) {
        entries.addAll(load(asset.id, month))
        ready = true
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(16.dp).widthIn(max = 480.dp).fillMaxWidth().fillMaxHeight(.9f),
            shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Transactions · $month", style = MaterialTheme.typography.titleLarge)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(asset.name, style = MaterialTheme.typography.titleMedium)
                    Text("Enter all buys and redemptions for this month. Saving replaces its flow totals. Leave an earlier opening purchase in asset details.", style = MaterialTheme.typography.bodySmall)
                    if (added != null && removed != null) {
                        Text("Recorded in / out   ${CurrencyFormatter.formatInr(added)} / ${CurrencyFormatter.formatInr(removed)}")
                    }
                    entries.forEachIndexed { index, trade ->
                        TextButton({ entries.removeAt(index) }) { Text("${trade.date}   ${CurrencyFormatter.formatInr(trade.amount)}   ×") }
                    }
                    DateFieldWithPicker(date, { date = it }, "Transaction date", modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(amount, { amount = it }, label = { Text("Amount (₹)") }, singleLine = true)
                    val d = runCatching { LocalDate.parse(date) }.getOrNull()
                    val n = amount.toDoubleOrNull()
                    val valid = ready && date.startsWith(month) && date >= asset.investmentDate &&
                        d != null && d <= LocalDate.now() && n != null && n in 0.01..1e12
                    if (date.isNotEmpty() && (d == null || !date.startsWith(month) || date < asset.investmentDate || d > LocalDate.now()))
                        Text("Choose a date in $month, on or after purchase and no later than today.", color = MaterialTheme.colorScheme.error)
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
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(close) { Text("Cancel") }
                    val closing = value.toDoubleOrNull()
                    val basis = cost.toDoubleOrNull()
                    Button({
                        saving = true
                        save(AssetMonthlyValueEntity(asset.id, month, closing!!, basis!!), entries.toList()) {
                            if (it) close() else { saving = false; error = true }
                        }
                    }, enabled = ready && !saving && amount.isBlank() && closing != null && basis != null &&
                        closing in 0.0..1e15 && basis in 0.0..1e15 && entries.isNotEmpty()) { Text("Save month") }
                }
            }
        }
    }
}
