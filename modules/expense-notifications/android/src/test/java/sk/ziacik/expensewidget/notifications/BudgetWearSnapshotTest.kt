package sk.ziacik.expensewidget.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class BudgetWearSnapshotTest {
	@Test
	fun `creates the versioned current-month summary sent to the watch`() {
		val snapshot =
			BudgetWearSnapshot.create(
				monthKey = "2026-08",
				spentMinor = 42_850,
				budgetMinor = 100_000,
				updatedAtMs = 1_775_860_800_000,
			)

		assertEquals(1, snapshot.schemaVersion)
		assertEquals("2026-08", snapshot.monthKey)
		assertEquals(42_850, snapshot.spentMinor)
		assertEquals(100_000L, snapshot.budgetMinor)
		assertEquals(1_775_860_800_000, snapshot.updatedAtMs)
	}

	@Test
	fun `keeps a missing budget distinct from zero`() {
		val snapshot =
			BudgetWearSnapshot.create(
				monthKey = "2026-08",
				spentMinor = 0,
				budgetMinor = null,
				updatedAtMs = 1,
			)

		assertNull(snapshot.budgetMinor)
	}

	@Test
	fun `rejects values that cannot be rendered as a valid budget summary`() {
		assertThrows(IllegalArgumentException::class.java) {
			BudgetWearSnapshot.create("2026-8", 0, 100_000, 1)
		}
		assertThrows(IllegalArgumentException::class.java) {
			BudgetWearSnapshot.create("2026-08", -1, 100_000, 1)
		}
		assertThrows(IllegalArgumentException::class.java) {
			BudgetWearSnapshot.create("2026-08", 0, 0, 1)
		}
		assertThrows(IllegalArgumentException::class.java) {
			BudgetWearSnapshot.create("2026-08", 0, 100_000, 0)
		}
	}
}
