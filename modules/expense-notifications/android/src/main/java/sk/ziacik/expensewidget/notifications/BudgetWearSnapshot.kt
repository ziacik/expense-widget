package sk.ziacik.expensewidget.notifications

internal class BudgetWearSnapshot private constructor(
	val schemaVersion: Int,
	val monthKey: String,
	val spentMinor: Long,
	val budgetMinor: Long?,
	val updatedAtMs: Long,
) {
	companion object {
		const val CURRENT_SCHEMA_VERSION = 1
		private val MONTH_KEY_PATTERN = Regex("^[0-9]{4}-(0[1-9]|1[0-2])$")

		fun create(
			monthKey: String,
			spentMinor: Long,
			budgetMinor: Long?,
			updatedAtMs: Long,
		): BudgetWearSnapshot {
			require(MONTH_KEY_PATTERN.matches(monthKey)) { "Month key must use YYYY-MM." }
			require(spentMinor in 0..ExpenseDatabase.MAX_SAFE_INTEGER) {
				"Spent amount is outside the safe-integer range."
			}
			require(budgetMinor == null || budgetMinor in 1..ExpenseDatabase.MAX_SAFE_INTEGER) {
				"Budget must be a positive safe integer when present."
			}
			require(updatedAtMs in 1..ExpenseDatabase.MAX_SAFE_INTEGER) {
				"Update time must be a positive safe integer."
			}

			return BudgetWearSnapshot(
				schemaVersion = CURRENT_SCHEMA_VERSION,
				monthKey = monthKey,
				spentMinor = spentMinor,
				budgetMinor = budgetMinor,
				updatedAtMs = updatedAtMs,
			)
		}
	}
}
