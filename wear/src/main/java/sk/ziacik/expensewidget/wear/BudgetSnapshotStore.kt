package sk.ziacik.expensewidget.wear

import android.content.Context

internal class BudgetSnapshotStore(context: Context) {
	private val preferences =
		context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

	fun read(): BudgetSnapshot? {
		val monthKey = preferences.getString(KEY_MONTH, null) ?: return null
		val budgetMinor =
			if (preferences.getBoolean(KEY_HAS_BUDGET, false)) {
				preferences.getLong(KEY_BUDGET_MINOR, 0)
			} else {
				null
			}
		return BudgetSnapshot(
			monthKey = monthKey,
			spentMinor = preferences.getLong(KEY_SPENT_MINOR, 0),
			budgetMinor = budgetMinor,
			updatedAtMs = preferences.getLong(KEY_UPDATED_AT_MS, 0),
		)
	}

	fun write(snapshot: BudgetSnapshot) {
		preferences.edit()
			.putString(KEY_MONTH, snapshot.monthKey)
			.putLong(KEY_SPENT_MINOR, snapshot.spentMinor)
			.putBoolean(KEY_HAS_BUDGET, snapshot.budgetMinor != null)
			.putLong(KEY_BUDGET_MINOR, snapshot.budgetMinor ?: 0)
			.putLong(KEY_UPDATED_AT_MS, snapshot.updatedAtMs)
			.apply()
	}

	private companion object {
		const val PREFERENCES_NAME = "budget_snapshot"
		const val KEY_MONTH = "month_key"
		const val KEY_SPENT_MINOR = "spent_minor"
		const val KEY_HAS_BUDGET = "has_budget"
		const val KEY_BUDGET_MINOR = "budget_minor"
		const val KEY_UPDATED_AT_MS = "updated_at_ms"
	}
}
