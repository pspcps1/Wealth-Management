package com.example.util

import com.example.data.local.entity.AssetEntity
import com.example.data.local.entity.AssetMonthlyValueEntity
import com.example.data.local.entity.CategoryEntity
import java.util.Locale

data class FinancialGoalOption(
    val id: String,
    val label: String,
    val emoji: String,
    val defaultTargetMultiplierOfMonthlyExpense: Double, // e.g., 6x for Emergency, 300x for FIRE
    val colorHex: String
)

data class GoalBucketProgress(
    val goal: FinancialGoalOption,
    val currentAllocatedValue: Double,
    val targetAmount: Double,
    val assetCount: Int,
    val assetNames: List<String>,
    val progressPercent: Double = if (targetAmount > 0.0) ((currentAllocatedValue / targetAmount) * 100.0).coerceIn(0.0, 100.0) else 0.0
)

object GoalTagHelper {

    private val GOAL_REGEX = Regex("""\[GOAL:([^\]]+)\]""", RegexOption.IGNORE_CASE)

    val presetGoals: List<FinancialGoalOption> = listOf(
        FinancialGoalOption(
            id = "EMERGENCY",
            label = "Emergency & Safety Net",
            emoji = "🛡️",
            defaultTargetMultiplierOfMonthlyExpense = 6.0,
            colorHex = "#0EA5E9"
        ),
        FinancialGoalOption(
            id = "RETIREMENT",
            label = "Retirement & FIRE",
            emoji = "🔥",
            defaultTargetMultiplierOfMonthlyExpense = 300.0,
            colorHex = "#8B5CF6"
        ),
        FinancialGoalOption(
            id = "WEALTH",
            label = "Long-Term Wealth",
            emoji = "📈",
            defaultTargetMultiplierOfMonthlyExpense = 120.0,
            colorHex = "#10B981"
        ),
        FinancialGoalOption(
            id = "HOME",
            label = "Home & Property",
            emoji = "🏠",
            defaultTargetMultiplierOfMonthlyExpense = 60.0,
            colorHex = "#F59E0B"
        ),
        FinancialGoalOption(
            id = "CHILD_EDU",
            label = "Child & Education",
            emoji = "🎓",
            defaultTargetMultiplierOfMonthlyExpense = 48.0,
            colorHex = "#EC4899"
        ),
        FinancialGoalOption(
            id = "PASSIVE_INCOME",
            label = "Fixed Income & Yield",
            emoji = "🏛️",
            defaultTargetMultiplierOfMonthlyExpense = 36.0,
            colorHex = "#3B82F6"
        )
    )

    fun extractExplicitGoalId(notes: String): String? {
        val match = GOAL_REGEX.find(notes) ?: return null
        return match.groupValues.getOrNull(1)?.trim()?.uppercase(Locale.US)
    }

    fun stripGoalTag(notes: String): String {
        return notes.replace(GOAL_REGEX, "").trim()
    }

    fun embedGoalTag(cleanNotes: String, goalId: String?): String {
        val stripped = stripGoalTag(cleanNotes)
        if (goalId.isNullOrBlank() || goalId == "AUTO") return stripped
        return if (stripped.isEmpty()) {
            "[GOAL:$goalId]"
        } else {
            "[GOAL:$goalId] $stripped"
        }
    }

    fun resolveGoalForAsset(asset: AssetEntity, category: CategoryEntity?): FinancialGoalOption {
        val explicitId = extractExplicitGoalId(asset.notes)
        if (explicitId != null) {
            presetGoals.find { it.id.equals(explicitId, ignoreCase = true) || it.label.equals(explicitId, ignoreCase = true) }?.let {
                return it
            }
        }

        val catId = (category?.id ?: asset.categoryId).lowercase(Locale.US)
        val group = (category?.groupType ?: "").uppercase(Locale.US)

        val inferredId = when {
            catId in setOf("bank_balance", "cash", "liquid_funds", "arbitrage_funds", "overnight_funds") || group == "CASH" ->
                "EMERGENCY"
            catId in setOf("epf", "ppf", "nps") || group == "RETIREMENT" ->
                "RETIREMENT"
            catId in setOf("child_plan", "ssy", "sukanya") ->
                "CHILD_EDU"
            catId in setOf("real_estate", "property", "reits") ->
                "HOME"
            catId in setOf("fd", "fixed_deposits", "rd", "recurring_deposits", "bonds", "corporate_bonds", "post_office") ->
                "PASSIVE_INCOME"
            else ->
                "WEALTH"
        }

        return presetGoals.first { it.id == inferredId }
    }

    fun calculateGoalBuckets(
        assets: List<AssetEntity>,
        categories: List<CategoryEntity>,
        currentValues: List<AssetMonthlyValueEntity>,
        monthlyExpenseBaseline: Double
    ): List<GoalBucketProgress> {
        val catById = categories.associateBy { it.id }
        val valByAssetId = currentValues.associateBy { it.assetId }
        if (monthlyExpenseBaseline <= 0.0) return emptyList()
        val effectiveMonthlyExp = monthlyExpenseBaseline

        val activeAssets = assets.filter { it.status == "ACTIVE" && it.categoryId != "money_lent" }
        val grouped = activeAssets.groupBy { asset ->
            resolveGoalForAsset(asset, catById[asset.categoryId]).id
        }

        return presetGoals.mapNotNull { goal ->
            val list = grouped[goal.id].orEmpty()
            val totalVal = list.sumOf { asset ->
                (valByAssetId[asset.id]?.value ?: asset.initialInvestedAmount).coerceAtLeast(0.0)
            }
            if (totalVal <= 0.0 && list.isEmpty()) return@mapNotNull null

            val target = effectiveMonthlyExp * goal.defaultTargetMultiplierOfMonthlyExpense
            GoalBucketProgress(
                goal = goal,
                currentAllocatedValue = totalVal,
                targetAmount = target,
                assetCount = list.size,
                assetNames = list.map { it.name }
            )
        }.sortedByDescending { it.currentAllocatedValue }
    }
}
