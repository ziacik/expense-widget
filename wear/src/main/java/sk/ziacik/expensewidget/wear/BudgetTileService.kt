package sk.ziacik.expensewidget.wear

import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.protolayout.layout.box
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.ProgressIndicatorColors
import androidx.wear.protolayout.material3.Typography.LABEL_LARGE
import androidx.wear.protolayout.material3.Typography.LABEL_MEDIUM
import androidx.wear.protolayout.material3.Typography.NUMERAL_EXTRA_SMALL
import androidx.wear.protolayout.material3.Typography.NUMERAL_MEDIUM
import androidx.wear.protolayout.material3.Typography.NUMERAL_SMALL
import androidx.wear.protolayout.material3.circularProgressIndicator
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.modifiers.LayoutModifier
import androidx.wear.protolayout.modifiers.background
import androidx.wear.protolayout.types.argb
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.Material3TileService
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.TileBuilders.Tile
import androidx.wear.tiles.tile
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

class BudgetTileService : Material3TileService() {
	override suspend fun MaterialScope.tileResponse(requestParams: TileRequest): Tile {
		val snapshot = BudgetSnapshotStore(this@BudgetTileService).read()
		return tile(Timeline.fromLayoutElement(layout(snapshot)))
	}

	private fun MaterialScope.layout(snapshot: BudgetSnapshot?): LayoutElement {
		val percentage = snapshot?.percentage()
		val statusColor = statusColor(percentage)
		val progress = snapshot?.progress() ?: 0f

		return box(
			circularProgressIndicator(
				staticProgress = progress,
				strokeWidth = 6f,
				gapSize = 2f,
				colors =
					ProgressIndicatorColors(
						indicatorColor = statusColor.argb,
						trackColor = TRACK_COLOR.argb,
					),
			),
			content(snapshot, percentage, statusColor),
			width = expand(),
			height = expand(),
			modifier = LayoutModifier.background(BACKGROUND_COLOR.argb),
		)
	}

	private fun MaterialScope.content(
		snapshot: BudgetSnapshot?,
		percentage: Long?,
		statusColor: Long,
	): LayoutElement {
		if (snapshot == null) {
			return primaryLayout(
				mainSlot = {
					text(
						getString(R.string.open_phone_app).layoutString,
						typography = LABEL_LARGE,
						color = SECONDARY_TEXT_COLOR.argb,
						maxLines = 2,
					)
				},
			)
		}

		val amount = formatAmount(snapshot.spentMinor)
		return primaryLayout(
			titleSlot = {
				text(
					monthLabel(snapshot.monthKey).layoutString,
					typography = LABEL_MEDIUM,
					color = SECONDARY_TEXT_COLOR.argb,
				)
			},
			mainSlot = {
				text(
					amount.layoutString,
					typography =
						when (amount.length) {
							in 0..7 -> NUMERAL_MEDIUM
							in 8..9 -> NUMERAL_SMALL
							else -> NUMERAL_EXTRA_SMALL
						},
					color = PRIMARY_TEXT_COLOR.argb,
					maxLines = 1,
				)
			},
			bottomSlot = {
				text(
					(
						percentage?.let { value -> "$value %" }
							?: getString(R.string.set_budget)
					).layoutString,
					typography = LABEL_LARGE,
					color = statusColor.argb,
					maxLines = 1,
				)
			},
		)
	}

	private fun formatAmount(amountMinor: Long): String {
		return NumberFormat.getCurrencyInstance(SLOVAK_LOCALE).run {
			currency = Currency.getInstance("EUR")
			minimumFractionDigits = 2
			maximumFractionDigits = 2
			format(BigDecimal.valueOf(amountMinor, 2))
		}
	}

	private fun monthLabel(monthKey: String): String {
		val monthIndex = monthKey.substring(5, 7).toInt() - 1
		return resources.getStringArray(R.array.month_names)[monthIndex]
	}

	private fun statusColor(percentage: Long?): Long {
		return when {
			percentage == null -> SECONDARY_TEXT_COLOR
			percentage >= 100 -> RED_COLOR
			percentage >= 75 -> AMBER_COLOR
			else -> GREEN_COLOR
		}
	}

	private companion object {
		val SLOVAK_LOCALE: Locale = Locale.forLanguageTag("sk-SK")
		const val BACKGROUND_COLOR = 0xFF101318
		const val TRACK_COLOR = 0xFF2B3138
		const val PRIMARY_TEXT_COLOR = 0xFFF4F6F8
		const val SECONDARY_TEXT_COLOR = 0xFFBAC2CC
		const val GREEN_COLOR = 0xFF58D68D
		const val AMBER_COLOR = 0xFFFFB74D
		const val RED_COLOR = 0xFFFF6B6B
	}
}
