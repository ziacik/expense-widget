package sk.ziacik.expensewidget.wear

import com.google.android.gms.wearable.DataMap
import kotlin.math.roundToLong

internal data class BudgetSnapshot(
	val monthKey: String,
	val spentMinor: Long,
	val budgetMinor: Long?,
	val updatedAtMs: Long,
) {
	fun percentage(): Long? {
		val budget = budgetMinor ?: return null
		return (spentMinor.toDouble() / budget.toDouble() * 100.0)
			.roundToLong()
			.coerceAtMost(MAX_SAFE_INTEGER)
	}

	fun progress(): Float {
		val budget = budgetMinor ?: return 0f
		return (spentMinor.toDouble() / budget.toDouble()).coerceIn(0.0, 1.0).toFloat()
	}

	companion object {
		const val DATA_PATH = "/budget/current"

		fun from(dataMap: DataMap): BudgetSnapshot? {
			if (dataMap.getInt(KEY_SCHEMA_VERSION) != CURRENT_SCHEMA_VERSION) {
				return null
			}
			val monthKey = dataMap.getString(KEY_MONTH) ?: return null
			val spentMinor = dataMap.getLong(KEY_SPENT_MINOR)
			val budgetMinor =
				if (dataMap.getBoolean(KEY_HAS_BUDGET)) {
					dataMap.getLong(KEY_BUDGET_MINOR)
				} else {
					null
				}
			val updatedAtMs = dataMap.getLong(KEY_UPDATED_AT_MS)
			if (!MONTH_KEY_PATTERN.matches(monthKey)) return null
			if (spentMinor !in 0..MAX_SAFE_INTEGER) return null
			if (budgetMinor != null && budgetMinor !in 1..MAX_SAFE_INTEGER) return null
			if (updatedAtMs !in 1..MAX_SAFE_INTEGER) return null

			return BudgetSnapshot(monthKey, spentMinor, budgetMinor, updatedAtMs)
		}

		private const val CURRENT_SCHEMA_VERSION = 1
		private const val MAX_SAFE_INTEGER = 9_007_199_254_740_991L
		private const val KEY_SCHEMA_VERSION = "schema_version"
		private const val KEY_MONTH = "month_key"
		private const val KEY_SPENT_MINOR = "spent_minor"
		private const val KEY_HAS_BUDGET = "has_budget"
		private const val KEY_BUDGET_MINOR = "budget_minor"
		private const val KEY_UPDATED_AT_MS = "updated_at_ms"
		private val MONTH_KEY_PATTERN = Regex("^[0-9]{4}-(0[1-9]|1[0-2])$")
	}
}
