package com.example.ui.theme

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

enum class Accent(val label: String, val primary: Color, val deep: Color, val secondary: Color,
                  val tint: Color, val border: Color, val background: Color) {
    LAGOON("Lagoon", Color(0xFF006C67), Color(0xFF102E43), Color(0xFF235570),
        Color(0xFFE0F4EF), Color(0xFFAFDAD3), Color(0xFFF4F8F7)),
    PLUM("Plum", Color(0xFF78417A), Color(0xFF352444), Color(0xFF51437F),
        Color(0xFFF6EAF8), Color(0xFFE3C8E9), Color(0xFFFAF7FA)),
    BLUE("Classic blue", Color(0xFF2563EB), Color(0xFF1D4ED8), Color(0xFF4F46E5),
        Color(0xFFEFF6FF), Color(0xFFBFDBFE), Color(0xFFF8FAFC));

    val gradient = Brush.linearGradient(listOf(deep, primary, secondary))

    companion object {
        var current by mutableStateOf(LAGOON)
            private set

        private fun prefs(context: Context) = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
        fun load(context: Context) {
            val name = prefs(context).getString("accent", null)
            current = entries.firstOrNull { it.name == name } ?: LAGOON
        }
        fun select(context: Context, name: String) {
            val next = entries.firstOrNull { it.name == name } ?: return
            prefs(context).edit().putString("accent", next.name).apply()
            current = next
        }
    }
}

@Composable
internal fun AccentPicker() {
    val context = LocalContext.current
    Surface(color = Color.White, shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Theme colour", style = MaterialTheme.typography.titleMedium)
            Text("Applies to all profiles", style = MaterialTheme.typography.bodySmall, color = HighDensityTextSecondary)
            Spacer(Modifier.height(10.dp))
            Accent.entries.forEach { option ->
                val selected = Accent.current == option
                Row(Modifier.fillMaxWidth().background(if (selected) option.tint else Color.Transparent,
                    RoundedCornerShape(12.dp)).selectable(selected, role = Role.RadioButton) {
                    Accent.select(context, option.name)
                }.testTag("accent_${option.name}").padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(30.dp).background(option.gradient, CircleShape))
                    Text(option.label, Modifier.weight(1f), color = option.deep)
                    RadioButton(selected, onClick = null)
                }
            }
        }
    }
}
