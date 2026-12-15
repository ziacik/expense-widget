package sk.ziacik.expensewidget.notifications

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class DigestFormatTest {
	@Test fun validateAddressAndNeutralizeSpreadsheetInput() {
		assertTrue(DigestFormat.valid("x+digest@example.com"))
		assertFalse(DigestFormat.valid("x@example.com,y@example.com"))
		assertFalse(DigestFormat.valid("x@example.com\r\nBcc: other@example.com"))
		assertEquals("' =SUM(A1)", DigestFormat.cell(" =SUM(A1)"))
		assertEquals("\"a,b\r\nc\"", DigestFormat.cell("a,b\r\nc"))
	}
	@Test fun localDateBoundaryAndMime() {
		val (date, cutoff) = DigestFormat.cutoff(Instant.parse("2026-03-29T22:30:00Z"))
		assertEquals(LocalDate.parse("2026-03-29"), date)
		assertEquals(Instant.parse("2026-03-29T22:00:00Z").toEpochMilli(), cutoff)
		val mime = DigestFormat.mime("x@example.com", date, "abc-123", "id,source,date,amount_minor,currency\r\n")
		assertTrue(mime.contains("Subject: [Dotmail Digest] Expense Widget 2026-03-29\r\n"))
		assertTrue(mime.contains("Content-Type: text/csv; charset=UTF-8"))
	}
	@Test fun noBlindRetryForAmbiguousStatus() {
		assertEquals("sent", DigestFormat.response(200))
		assertEquals("reauth", DigestFormat.response(401))
		assertEquals("ready", DigestFormat.response(429))
		assertEquals("uncertain", DigestFormat.response(503))
	}
}
