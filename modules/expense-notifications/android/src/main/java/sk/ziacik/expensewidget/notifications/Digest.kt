package sk.ziacik.expensewidget.notifications

import android.accounts.Account
import android.content.Context
import androidx.work.*
import com.google.android.gms.auth.api.identity.*
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import org.json.JSONObject
import java.net.URI
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Base64
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

internal object DigestFormat {
	val recipient = Regex("[A-Za-z0-9][A-Za-z0-9._+%-]{0,63}@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+")
	fun valid(value: String) = value.length <= 254 && recipient.matches(value)
	fun cell(value: String): String {
		val safe = if (value.trimStart().firstOrNull() in listOf('=', '+', '-', '@') ||
			value.firstOrNull() in listOf('\t', '\r', '\n')) "'$value" else value
		return if (safe.any { it in ",\"\r\n" }) "\""+ safe.replace("\"", "\"\"") + "\"" else safe
	}
	fun cutoff(now: Instant): Pair<LocalDate, Long> {
		val zone = ZoneId.of("Europe/Bratislava")
		val today = now.atZone(zone).toLocalDate()
		return today.minusDays(1) to today.atStartOfDay(zone).toInstant().toEpochMilli()
	}
	fun mime(address: String, day: LocalDate, id: String, csv: String): String {
		require(valid(address) && id.matches(Regex("[a-z0-9-]+")))
		val bound = "expense-$id"
		val encoded = Base64.getMimeEncoder(76, "\r\n".toByteArray()).encodeToString(csv.toByteArray(Charsets.UTF_8))
		return listOf(
			"To: $address", "Subject: [Dotmail Digest] Expense Widget $day",
			"Message-ID: <expense-widget-$id@expense-widget.invalid>", "MIME-Version: 1.0",
			"Content-Type: multipart/mixed; boundary=\"$bound\"", "", "--$bound",
			"Content-Type: text/plain; charset=UTF-8", "", "Daily Expense Widget CSV through $day.",
			"--$bound", "Content-Type: text/csv; charset=UTF-8",
			"Content-Disposition: attachment; filename=\"expense-widget-$day.csv\"",
			"Content-Transfer-Encoding: base64", "", encoded, "--$bound--", "",
		).joinToString("\r\n")
	}
	fun response(code: Int) = when (code) {
		in 200..299 -> "sent"
		401 -> "reauth"
		429 -> "ready"
		400, 403, 404, 413 -> "rejected"
		else -> "uncertain"
	}
}
internal object DigestGoogle {
	private val scope = Scope("https://www.googleapis.com/auth/gmail.send")
	fun request(account: String): AuthorizationRequest = AuthorizationRequest.builder()
		.setAccount(Account(account, "com.google")).setRequestedScopes(listOf(scope))
		.setOptOutIncludingGrantedScopes(true).build()
	fun token(result: AuthorizationResult): String? =
		result.accessToken?.takeIf { it.isNotBlank() && scope.scopeUri in result.grantedScopes }
}

internal data class DigestConfig(val session: String, val to: String, val account: String,
	val cursor: Long, val lastDay: String, val state: String)
internal data class DigestBatch(val first: Long, val last: Long, val csv: String)

internal class DigestStore(context: Context) {
	val prefs = context.getSharedPreferences("dotmail_digest_v1", Context.MODE_PRIVATE)
	private val db = ExpenseDatabase.getInstance(context)
	fun config(): DigestConfig? = synchronized(lock) {
		val id = prefs.getString("session", null) ?: return@synchronized null
		DigestConfig(id, prefs.getString("to", "").orEmpty(), prefs.getString("account", "").orEmpty(),
			prefs.getLong("cursor", 0), prefs.getString("last_day", "").orEmpty(),
			prefs.getString("state", "ready").orEmpty())
	}
	fun enable(address: String, account: String): Boolean = synchronized(lock) {
		if (config() != null || !DigestFormat.valid(address)) return@synchronized false
		val cursor = db.readableDatabase.rawQuery("SELECT COALESCE(MAX(id), 0) FROM transactions", null).use {
			check(it.moveToFirst())
			it.getLong(0)
		}
		prefs.edit().putString("session", UUID.randomUUID().toString()).putString("to", address)
			.putString("account", account).putLong("cursor", cursor).putString("state", "ready").commit()
	}
	fun disable(): Boolean = synchronized(dispatchLock) { synchronized(lock) { prefs.edit().clear().commit() } }
	fun reauthorize(session: String): Boolean = synchronized(lock) {
		val current = config()
		current?.session == session && current.state in setOf("ready", "reauth", "rejected") &&
			prefs.edit().putString("state", "ready").commit()
	}
	fun batch(config: DigestConfig, cutoff: Long): DigestBatch? = db.readableDatabase.rawQuery(
		"""SELECT id, substr(occurred_at_local, 1, 10), amount_minor FROM transactions
			WHERE id > ? AND kind = 'card-expense' AND currency = 'EUR'
			AND id < COALESCE((SELECT MIN(id) FROM transactions WHERE id > ? AND created_at_ms >= ?),
				9223372036854775807) ORDER BY id""".trimIndent(),
		arrayOf(config.cursor.toString(), config.cursor.toString(), cutoff.toString()),
	).use { rows ->
		if (!rows.moveToFirst()) return@use null
		val first = rows.getLong(0)
		var last = first
		val csv = buildString {
			append("id,source,date,amount_minor,currency\r\n")
			do {
				last = rows.getLong(0)
				append(listOf("${config.session}-$last", "expense-widget", rows.getString(1),
					rows.getLong(2).toString(), "EUR").joinToString(",", transform = DigestFormat::cell))
				append("\r\n")
			} while (rows.moveToNext())
		}
		DigestBatch(first, last, csv)
	}
	fun claim(expected: DigestConfig, day: String, last: Long): Boolean = synchronized(lock) {
		if (config() != expected || active) return@synchronized false
		prefs.edit().putString("state", "pending").putString("pending_day", day)
			.putLong("pending_last", last).commit().also { active = it }
	}
	// The upload authorization is linearized against disable() here, immediately before dispatch.
	fun dispatch(expected: DigestConfig, stopped: () -> Boolean, write: () -> Unit): Boolean = synchronized(dispatchLock) {
		val current = config()
		if (!active() || current?.session != expected.session || current.state != "pending" || stopped()) {
			return@synchronized false
		}
		write()
		true
	}
	fun active(): Boolean = synchronized(lock) { active }
	fun markReauth(expected: DigestConfig) = synchronized(lock) {
		if (config() == expected) prefs.edit().putString("state", "reauth").commit()
	}
	fun finish(expected: DigestConfig, state: String) = synchronized(lock) {
		active = false
		val current = config()
		if (current?.session != expected.session || current.state != "pending") return@synchronized
		when (state) {
			"sent" -> advance()
			"uncertain" -> prefs.edit().putString("state", state).commit()
			else -> prefs.edit().putString("state", state).remove("pending_day").remove("pending_last").commit()
		}
	}
	fun skip(): Boolean = synchronized(lock) {
		!active && config()?.state in setOf("pending", "uncertain") && advance()
	}
	private fun advance() = prefs.edit().putString("state", "ready")
		.putString("last_day", prefs.getString("pending_day", ""))
		.putLong("cursor", prefs.getLong("pending_last", 0))
		.remove("pending_day").remove("pending_last").commit()
	private companion object { val lock = Any(); val dispatchLock = Any(); var active = false }
}

class DigestWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
	override fun doWork(): Result {
		val store = DigestStore(applicationContext)
		val config = store.config() ?: return Result.success()
		val (day, cutoff) = DigestFormat.cutoff(Instant.now())
		if (config.state != "ready" || config.lastDay >= day.toString()) return Result.success()
		val batch = try { store.batch(config, cutoff) } catch (_: Exception) { return Result.retry() }
			?: return Result.success()
		val client = Identity.getAuthorizationClient(applicationContext)
		val result = try {
			Tasks.await(client.authorize(DigestGoogle.request(config.account)), 30, TimeUnit.SECONDS)
		} catch (error: Exception) {
			val code = ((error as? java.util.concurrent.ExecutionException)?.cause as? com.google.android.gms.common.api.ApiException)?.statusCode
			if (code != null && code !in setOf(7, 8, 14, 15, 17)) {
				store.markReauth(config)
				return Result.success()
			}
			return Result.retry()
		}
		val token = if (result.hasResolution()) null else DigestGoogle.token(result)
		if (token == null) {
			store.markReauth(config)
			return Result.success()
		}
		val mime = DigestFormat.mime(config.to, day, "${config.session}-${batch.first}-${batch.last}", batch.csv)
		val raw = Base64.getUrlEncoder().withoutPadding().encodeToString(mime.toByteArray(Charsets.UTF_8))
		val json = JSONObject().put("raw", raw).toString().toByteArray(Charsets.UTF_8)
		if (isStopped || !store.claim(config, day.toString(), batch.last)) return Result.success()
		var outcome = "uncertain"
		try {
			outcome = send(token, json) { write -> store.dispatch(config, { isStopped }, write) }
		} finally {
			store.finish(config, outcome)
		}
		if (outcome == "reauth") client.clearToken(ClearTokenRequest.builder().setToken(token).build())
		return if (outcome == "ready") Result.retry() else Result.success()
	}
	private fun send(token: String, body: ByteArray, dispatch: (() -> Unit) -> Boolean): String {
		val connection = URI("https://gmail.googleapis.com/gmail/v1/users/me/messages/send").toURL()
			.openConnection() as HttpsURLConnection
		return try {
			connection.requestMethod = "POST"
			connection.instanceFollowRedirects = false
			connection.connectTimeout = 20_000
			connection.readTimeout = 30_000
			connection.doOutput = true
			connection.setFixedLengthStreamingMode(body.size) // no transparent POST replay
			connection.setRequestProperty("Authorization", "Bearer $token")
			connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
			// Obtaining the stream may connect and send headers, but does not write the CSV.
			val stream = connection.outputStream
			if (!dispatch { stream.use { it.write(body) } }) return "ready"
			DigestFormat.response(connection.responseCode)
		} catch (_: Exception) {
			"uncertain"
		} finally {
			connection.disconnect()
		}
	}
	companion object {
		private const val WORK = "expense-dotmail-digest"
		internal fun schedule(context: Context) {
			val request = PeriodicWorkRequest.Builder(DigestWorker::class.java, 1, TimeUnit.HOURS)
				.setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
			WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
		}
		internal fun cancel(context: Context) {
			WorkManager.getInstance(context).cancelUniqueWork(WORK)
		}
	}
}
