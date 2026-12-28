package com.example.ui.screens.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.components.CurrencyFormatter
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val ink = Color(0xFF102C42)
internal val muted = Color(0xFF526779)
internal val green = Color(0xFF006D61)
internal val coral = Color(0xFFB53832)
internal val mint get() = com.example.ui.theme.HighDensityPrimaryContainer
internal val paper get() = com.example.ui.theme.HighDensityBg
internal val edge = Color(0xFFDFE7EC)
internal val shape = RoundedCornerShape(20.dp)
internal fun YearMonth.label() = format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH))
internal fun money(x: Double, sign: Boolean = false) = CurrencyFormatter.formatInr(x, sign)
internal fun precise(x: Double) = CurrencyFormatter.formatPaise(x)
internal fun Double.input() = if (this == 0.0) "" else toBigDecimal().stripTrailingZeros().toPlainString()
internal fun String.amount() = replace(",", "").trim().ifBlank { "0" }.toDoubleOrNull()
    ?.takeIf { it.isFinite() && it in 0.0..1E13 }
internal fun String.period() = runCatching { YearMonth.parse(trim()) }.getOrNull()?.takeIf { it.year in 1900..2100 }

@Composable
internal fun Panel(title: String, body: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), color = Color.White, shape = shape, border = BorderStroke(1.dp, edge)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (title.isNotBlank()) Text(title, color = ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            body()
        }
    }
}

@Composable
internal fun Hint(text: String, color: Color = muted) {
    Text(text, color = color, fontSize = 13.sp, lineHeight = 19.sp)
}

@Composable
internal fun Metric(label: String, value: String, color: Color = ink) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 255.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f) {
            Column { Hint(label); Text(value, color = color, fontWeight = FontWeight.SemiBold) }
        } else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Hint(label) }
            Text(value, color = color, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                modifier = Modifier.widthIn(max = this@BoxWithConstraints.maxWidth * .6f))
        }
    }
}

@Composable
internal fun Choice(label: String, value: String, options: List<String>, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Hint(label)
                Text(value, color = ink, fontWeight = FontWeight.SemiBold)
            }
            Icon(Icons.Default.ExpandMore, null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 340.dp)) {
            options.forEachIndexed { i, name ->
                DropdownMenuItem(text = { Text(name) }, onClick = { open = false; onSelect(i) })
            }
        }
    }
}

@Composable
internal fun Amount(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        isError = value.amount() == null, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
}

@Composable
internal fun Sheet(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.safeDrawingPadding().imePadding().padding(12.dp).widthIn(max = 520.dp).fillMaxWidth(),
            color = Color.White, shape = shape) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, color = ink, fontWeight = FontWeight.Bold, fontSize = 21.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = close) { Icon(Icons.Default.Close, "Close") }
                }
                content()
            }
        }
    }
}

@Composable
internal fun Action(label: String, enabled: Boolean = true, click: () -> Unit) {
    Button(onClick = click, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(13.dp), colors = ButtonDefaults.buttonColors(containerColor = green)) {
        Text(label, fontWeight = FontWeight.SemiBold)
    }
}
