package sk.ziacik.expensewidget.wear

import android.util.Log
import androidx.wear.tiles.TileService
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService

class BudgetDataListenerService : WearableListenerService() {
	override fun onDataChanged(dataEvents: DataEventBuffer) {
		var changed = false
		dataEvents
			.filter { event ->
				event.type == DataEvent.TYPE_CHANGED &&
					event.dataItem.uri.path == BudgetSnapshot.DATA_PATH
			}
			.forEach { event ->
				try {
					BudgetSnapshot
						.from(DataMapItem.fromDataItem(event.dataItem).dataMap)
						?.let { snapshot ->
							BudgetSnapshotStore(this).write(snapshot)
							changed = true
						}
				} catch (error: RuntimeException) {
					Log.w(TAG, "Ignoring an invalid budget snapshot.", error)
				}
			}

		if (changed) {
			TileService.getUpdater(applicationContext).requestUpdate(BudgetTileService::class.java)
		}
	}

	private companion object {
		const val TAG = "BudgetDataListener"
	}
}
