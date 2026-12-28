package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.example.ui.screens.home.*
import com.example.util.SnapshotImporter
import kotlinx.coroutines.*

@Composable
fun SnapshotImportDialog(
    initialJsonText: String = "",
    destination: String? = null,
    onDismiss: () -> Unit,
    onImportConfirmed: (jsonString: String) -> Unit
) {
    var json by remember { mutableStateOf(initialJsonText) }
    var paste by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preview by produceState<com.example.util.ImportPreview?>(null, json) {
        value = null
        if (json.isNotBlank()) value = withContext(Dispatchers.Default) { SnapshotImporter.parsePreview(json) }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            loading = true
            json = ""
            error = null
            try {
                json = withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openInputStream(uri)).bufferedReader().use { reader ->
                        val result = StringBuilder()
                        val buffer = CharArray(8192)
                        while (true) {
                            val length = reader.read(buffer)
                            if (length < 0) break
                            require(result.length + length <= 5 * 1024 * 1024)
                            result.append(buffer, 0, length)
                        }
                        result.toString().removePrefix("\uFEFF").trim().also { require(it.isNotBlank()) }
                    }
                }
                paste = false
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "Choose a readable portfolio snapshot up to 5 MB."
            } finally { loading = false }
        }
    }
    Sheet("Portfolio snapshot · JSON", onDismiss) {
        Metric("Import to", destination ?: "Profiles in file")
        Hint(if (destination == null) "Missing owners default to Me." else "Rows without an owner go to $destination. Switch to Household for files with multiple owners.")
        Hint("Choose an exported JSON file. You’ll review the month and balances before saving.")
        OutlinedButton({ picker.launch(arrayOf("application/json", "text/*", "application/octet-stream")) },
            Modifier.fillMaxWidth().testTag("dialog_snapshot_import"), enabled = !loading) {
            Text(if (json.isBlank()) "Choose JSON file" else "Choose another file")
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (paste) OutlinedTextField(json, { json = it; error = null }, Modifier.fillMaxWidth(), minLines = 2,
            maxLines = 5, label = { Text("Snapshot JSON") })
        else if (json.isBlank()) TextButton({ paste = true }) { Text("Paste JSON instead") }
        error?.let { Hint(it, coral) }
        val data = preview
        if (data != null && !loading) {
            if (data.months.size > 1) {
                Metric("Months", "${data.months.first()} – ${data.months.last()}")
                Hint("${data.months.size} statements. Assets and examples below are for ${data.snapshotId}.")
            } else Metric("Month", data.snapshotId)
            Metric("Balances, including closed", data.holdingsCount.toString())
            Metric("Recurring items", data.sipsCount.toString())
            if (destination == null) {
                Metric("Profiles in file", data.profileCount.toString())
                if (data.profileNames.isEmpty()) Hint("New profile IDs get temporary names. Rename them in Review.")
                else Hint("Profiles in file · " + data.profileNames.joinToString(" · "))
            }
            Metric("Assets in file", precise(data.totalValue), green)
            HorizontalDivider()
            data.sampleHoldings.forEach { Hint(it) }
            Hint(if (data.addMissingOnly) "Only adds missing records. Keeps matching balances and schedules."
                else "Updates matching balances and recurring items. Other holdings stay unchanged.")
            Button({ onImportConfirmed(json) }, Modifier.fillMaxWidth().testTag("btn_confirm_import_json")) {
                Text(if (data.months.size > 1) "Import ${data.months.size} months" else "Import ${data.snapshotLabel}")
            }
        } else if (json.isNotBlank() && !loading) Hint("Check the snapshot format and amounts.")
    }
}
