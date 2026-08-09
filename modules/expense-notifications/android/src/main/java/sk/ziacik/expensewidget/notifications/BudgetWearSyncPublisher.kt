package sk.ziacik.expensewidget.notifications

import android.content.Context
import android.util.Log
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import java.util.concurrent.Executors

internal object BudgetWearSyncPublisher {
	private val executor = Executors.newSingleThreadExecutor()

	fun requestSync(context: Context) {
		val applicationContext = context.applicationContext
		try {
			executor.execute {
				try {
					val month = ExpenseWidgetRolloverScheduler.currentMonth()
					val snapshot =
						BudgetWearSnapshot.create(
							monthKey = month.key,
							spentMinor =
								ExpenseRepository
									.getInstance(applicationContext)
									.getWidgetProjection(month.key)
									.totalMinor,
							budgetMinor = MonthlyBudgetStore(applicationContext).get(),
							updatedAtMs = System.currentTimeMillis(),
						)
					val request =
						PutDataMapRequest.create(DATA_PATH).run {
							dataMap.putInt(KEY_SCHEMA_VERSION, snapshot.schemaVersion)
							dataMap.putString(KEY_MONTH, snapshot.monthKey)
							dataMap.putLong(KEY_SPENT_MINOR, snapshot.spentMinor)
							dataMap.putBoolean(KEY_HAS_BUDGET, snapshot.budgetMinor != null)
							snapshot.budgetMinor?.let { budgetMinor ->
								dataMap.putLong(KEY_BUDGET_MINOR, budgetMinor)
							}
							dataMap.putLong(KEY_UPDATED_AT_MS, snapshot.updatedAtMs)
							asPutDataRequest().setUrgent()
						}

					Wearable
						.getDataClient(applicationContext)
						.putDataItem(request)
						.addOnFailureListener { error ->
							Log.w(TAG, "Could not synchronize the budget summary to Wear OS.", error)
						}
				} catch (error: Exception) {
					Log.w(TAG, "Could not prepare the Wear OS budget summary.", error)
				}
			}
		} catch (error: RuntimeException) {
			Log.w(TAG, "Could not enqueue the Wear OS budget synchronization.", error)
		}
	}

	private const val TAG = "BudgetWearSync"
	private const val DATA_PATH = "/budget/current"
	private const val KEY_SCHEMA_VERSION = "schema_version"
	private const val KEY_MONTH = "month_key"
	private const val KEY_SPENT_MINOR = "spent_minor"
	private const val KEY_HAS_BUDGET = "has_budget"
	private const val KEY_BUDGET_MINOR = "budget_minor"
	private const val KEY_UPDATED_AT_MS = "updated_at_ms"
}
