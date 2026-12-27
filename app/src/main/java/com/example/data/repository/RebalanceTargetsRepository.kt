package com.example.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.example.domain.engine.ReportingAnalyticsEngine
import com.example.domain.model.TargetAllocationBucket
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class RebalanceTargetsRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("rebalance_targets_prefs", Context.MODE_PRIVATE)

    private val _targets = MutableStateFlow(loadTargets())
    val targets: StateFlow<List<TargetAllocationBucket>> = _targets.asStateFlow()

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> _targets.value = loadTargets() }
    init { prefs.registerOnSharedPreferenceChangeListener(listener) }

    private fun loadTargets(): List<TargetAllocationBucket> {
        val defaults = ReportingAnalyticsEngine.defaultTargetAllocations()
        return defaults.map { bucket ->
            val saved = prefs.getFloat("target_${bucket.bucketId}", bucket.targetPercent.toFloat()).toDouble()
            bucket.copy(targetPercent = saved.coerceIn(0.0, 100.0))
        }
    }

    fun updateTargets(updated: List<TargetAllocationBucket>) {
        val total = updated.sumOf { it.targetPercent.coerceAtLeast(0.0) }
        val normalized = if (total > 0.0) {
            updated.map { it.copy(targetPercent = (it.targetPercent.coerceAtLeast(0.0) / total) * 100.0) }
        } else {
            ReportingAnalyticsEngine.defaultTargetAllocations()
        }

        prefs.edit().apply {
            normalized.forEach { bucket ->
                putFloat("target_${bucket.bucketId}", bucket.targetPercent.toFloat())
            }
            apply()
        }
        _targets.value = normalized
    }

    fun resetDefaults() {
        val defaults = ReportingAnalyticsEngine.defaultTargetAllocations()
        prefs.edit().clear().apply()
        _targets.value = defaults
    }
}
