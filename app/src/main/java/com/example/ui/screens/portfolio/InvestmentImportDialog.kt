package com.example.ui.screens.portfolio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.repository.StatementPlan
import com.example.ui.screens.home.*
import com.example.util.InvestmentStatementParser
import com.example.util.InvestmentStatementType
import com.example.util.ParsedInvestmentStatement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.YearMonth

@Composable
fun InvestmentImportDialog(
    viewModel: PortfolioViewModel,
    onDismiss: () -> Unit,
    onApplied: (String, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val people by viewModel.people.collectAsStateWithLifecycle()
    var snapshot by remember { mutableStateOf(false) }
    if (snapshot) {
        com.example.ui.components.SnapshotImportDialog(destination = people.find { it.id == viewModel.ownerId }?.name, onDismiss = { snapshot = false }) { json ->
            viewModel.importJsonSnapshot(json) { date -> onApplied(viewModel.ownerId.orEmpty(), date) }
            onDismiss()
        }
        return
    }
    var owner by remember { mutableStateOf(viewModel.ownerId ?: "self") }
    var statement by remember { mutableStateOf<ParsedInvestmentStatement?>(null) }
    var plan by remember { mutableStateOf<StatementPlan?>(null) }
    var type by remember { mutableStateOf(InvestmentStatementType.AUTO_DETECT) }
    var month by remember { mutableStateOf("") }
    var update by remember { mutableStateOf(true) }
    var pasted by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var count by remember { mutableIntStateOf(10) }

    var document by remember { mutableStateOf<android.net.Uri?>(null) }
    fun read(source: android.net.Uri? = null, parse: () -> ParsedInvestmentStatement) {
        document = source
        busy = true
        error = null
        scope.launch {
            try {
                val parsed = withContext(Dispatchers.IO) { parse() }
                require(parsed.holdings.isNotEmpty()) { "No holdings found. Check the headers or choose a statement type." }
                month = parsed.targetSnapshotId.ifBlank { YearMonth.now().toString() }
                statement = parsed
            } catch (e: Exception) {
                error = e.message ?: "Could not read statement."
            } finally { busy = false }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) read(uri) {
            requireNotNull(context.contentResolver.openInputStream(uri)).use {
                InvestmentStatementParser.parseStream(context, it, requestedType = type)
            }
        }
    }
    LaunchedEffect(owner, statement, month) {
        plan = null
        val parsed = statement ?: return@LaunchedEffect
        error = null
        try { plan = withContext(Dispatchers.Default) { viewModel.preview(parsed, owner, month.trim()) } }
        catch (e: IllegalArgumentException) { error = e.message }
    }
    Sheet(if (success != null) "Import complete" else if (statement == null) "Import investments" else "Review changes",
        { if (!busy) onDismiss() }) {
        if (success != null) {
            Hint(success!!, green)
            Action("Done", click = onDismiss)
            return@Sheet
        }
        if (statement == null) {
            Action("Import portfolio snapshot · JSON", !busy) { snapshot = true }
            HorizontalDivider()
            Text("Broker statement", color = ink)
        }
        if (!busy) Choice("Owner", people.find { it.id == owner }?.name ?: "Choose", people.map { it.name }) {
            plan = null
            owner = people[it].id
        }
        val parsed = statement
        if (parsed == null) {
            val types = InvestmentStatementType.values()
            Choice("Statement type", type.displayName, types.map { it.displayName }) { type = types[it] }
            Hint("Use an XLSX, CSV or TSV file. You can add investments or refresh an existing month. Processing stays on your device.")
            Hint("Already saved the balances? Upload Scheme Name,Folio,XIRR with rates like 12.5%. A matching month and fund are required.")
            Action("Choose spreadsheet", !busy) { picker.launch(arrayOf("*/*")) }
            OutlinedTextField(pasted, { pasted = it }, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth(),
                label = { Text("Or paste rows with headers") },
                placeholder = { Text("Scheme Name,Folio,Invested,Current Value") })
            OutlinedButton({ read { InvestmentStatementParser.parseText(pasted, type) } },
                Modifier.fillMaxWidth(), enabled = pasted.isNotBlank() && !busy) { Text("Review pasted rows") }
        } else {
            Hint("${parsed.investmentType.displayName} · ${parsed.statementDate.ifBlank { "Date missing. Confirm month." }}")
            OutlinedTextField(month, { month = it }, singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                label = { Text("Update month (YYYY-MM)") }, isError = month.period() == null)
            plan?.let { preview ->
                val selected = preview.rows.filter { update || it.asset == null }
                Metric("New holdings", preview.newCount.toString())
                Metric("Existing matches", preview.existingCount.toString())
                if (preview.duplicates > 0) Hint("${preview.duplicates} duplicate rows will be skipped.")
                if (preview.existingCount > 0) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(update, { update = it }, enabled = !busy)
                        Text("Update existing holdings")
                    }
                    Hint(if (selected.any { it.row.rateOnly }) "XIRR-only rows keep all saved amounts and dates." else "Updates selected values, costs and supplied XIRR. Recorded transactions stay unchanged.")
                }
                if (selected.any { !it.row.costKnown }) Hint("Missing costs use the saved cost or, for new holdings, current value.")
                Metric("Selected value", precise(selected.sumOf { it.row.currentValue }), green)
                Action("Apply ${selected.size} holdings", !busy && month.period() != null && selected.isNotEmpty()) {
                    busy = true
                    scope.launch {
                        try {
                            val result = viewModel.importInvestmentStatement(parsed, month.trim(), owner, update)
                            success = result.message
                            document?.let { viewModel.attachStatement(it, owner, result.snapshotId) }
                            onApplied(owner, result.snapshotId)
                        } catch (e: Exception) { error = e.message ?: "Import failed. Check the statement." }
                        finally { busy = false }
                    }
                }
                preview.rows.take(count).forEach { (row, asset) ->
                    val action = if (asset == null) "Add" else if (update) "Update" else "Skip"
                    Metric("$action · ${row.name}", precise(row.currentValue))
                    if (month.period() != null) row.xirrPercent?.let { rate ->
                        Hint(com.example.domain.finance.statementReturnLabel(row.investedAmount, row.currentValue, rate,
                            com.example.domain.finance.statementClose(month.trim(), parsed.statementDate)))
                        Hint("Equivalent single purchase. The first SIP may have been earlier.")
                    }
                    if (row.identifier.isNotBlank()) Hint("Ending ${row.identifier.takeLast(4)}")
                }
                if (count < preview.rows.size) TextButton({ count += 25 }) { Text("Show more") }
            }
            TextButton({ statement = null; plan = null; error = null }, enabled = !busy) { Text("Choose another file") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Hint(it, coral) }
    }
}
