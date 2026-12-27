package com.example.ui.screens.calculators

import com.example.data.repository.UserProfile
import com.example.domain.finance.Planning

data class CalculatorAutoPrefillData(
    val plan: Planning? = null,
    val currentNetWorth: Double = 0.0,
    val monthlySipAmount: Double = 0.0,
    val avgMonthlyExpense: Double = 0.0,
    val currentAge: Int = 28,
    val userProfile: UserProfile = UserProfile(),
    val hasUserData: Boolean = false
)

fun com.example.ui.screens.dashboard.DashboardUiState.prefill() = planning?.let {
    CalculatorAutoPrefillData(it, it.netWorth, it.resolved.monthlyInvestment, it.resolved.monthlyExpenses,
        userProfile.calculatedAge ?: it.settings.currentAge, userProfile, it.value > 0 || it.scheduled || it.expenses > 0)
}
