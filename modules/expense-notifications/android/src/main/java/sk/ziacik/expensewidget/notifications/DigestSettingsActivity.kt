package sk.ziacik.expensewidget.notifications

import android.accounts.AccountManager
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.text.InputType
import android.widget.*
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.AccountPicker

@Suppress("DEPRECATION")
class DigestSettingsActivity : Activity() {
	private lateinit var store: DigestStore
	private lateinit var panel: LinearLayout
	private var destination = ""
	private var account: String? = null
	private var reconnect: String? = null
	private var busy = false
	private var disabling = false
	private var error: String? = null
	private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
		if (!busy && !isFinishing && !isDestroyed) render()
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		store = DigestStore(this)
		destination = savedInstanceState?.getString("to").orEmpty()
		account = savedInstanceState?.getString("account")
		reconnect = savedInstanceState?.getString("session")
		busy = savedInstanceState?.getBoolean("busy") == true
		title = "Denný prehľad Dotmail"
		val pad = (20 * resources.displayMetrics.density).toInt()
		panel = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			setPadding(pad, pad, pad, pad)
		}
		setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(panel) })
	}
	override fun onStart() {
		super.onStart()
		store.prefs.registerOnSharedPreferenceChangeListener(listener)
		if (store.config() != null) DigestWorker.schedule(this)
		render()
	}
	override fun onStop() {
		store.prefs.unregisterOnSharedPreferenceChangeListener(listener)
		super.onStop()
	}
	override fun onSaveInstanceState(outState: Bundle) {
		outState.putString("to", destination)
		outState.putString("account", account)
		outState.putString("session", reconnect)
		outState.putBoolean("busy", busy)
		super.onSaveInstanceState(outState)
	}

	private fun render() {
		panel.removeAllViews()
		label("Denný prehľad Dotmail", 24f)
		label("Raz denne odošle CSV s novými výdavkami z vybraného Gmail účtu: iba ID, zdroj, dátum, suma a mena. Záznamy spred zapnutia sa neodosielajú.")
		error?.let { label(it) }
		if (disabling) {
			label("Vypínam odosielanie…")
			return
		}
		if (busy) {
			label("Čakám na potvrdenie od Googlu…")
			button("Zrušiť") { done("Prepojenie bolo zrušené.") }
			return
		}
		val config = store.config()
		if (config == null) {
			label("Vypnuté")
			val input = EditText(this).apply {
				hint = "Adresa príjemcu"
				inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
				setSingleLine(true)
				setText(destination)
			}
			panel.addView(input)
			button("Pripojiť Gmail a zapnúť") {
				destination = input.text.toString().trim()
				if (!DigestFormat.valid(destination)) input.error = "Zadaj jednu platnú e-mailovú adresu."
				else confirm("Povoliť denné odosielanie?",
					"Nové výdavky sa automaticky odošlú na $destination. Google povolí iba odosielanie, nie čítanie pošty.", "Pokračovať") { choose() }
			}
			return
		}
		label("Zapnuté · ${config.to}")
		label("Odosielateľ: ${config.account}")
		if (config.lastDay.isNotEmpty()) label("Spracované do: ${config.lastDay}")
		when (config.state) {
			"reauth", "rejected" -> {
				label(if (config.state == "reauth") "Google vyžaduje opätovné pripojenie. Dovtedy sa nič neodošle."
					else "Gmail odmietol odoslanie. Skontroluj Gmail API a prepojenie účtu.")
				button("Znova pripojiť Gmail") { reconnect = config.session; authorize(config.account) }
			}
			"pending", "uncertain" -> {
				if (store.active()) label("Prebieha odosielanie.")
				else {
					label("Nie je isté, či Gmail prehľad prijal. Skontroluj Odoslané. Prehľad sa znova neodošle.")
					button("Pokračovať bez opakovania") {
						confirm("Preskočiť tento prehľad?", "Ak ho Gmail neprijal, tieto výdavky e-mailom neprídu. V appke zostanú.", "Preskočiť") {
							if (!store.skip()) done("Prehľad sa nepodarilo preskočiť.") else render()
						}
					}
				}
			}
		}
		button("Vypnúť") {
			confirm("Vypnúť denné odosielanie?", "Už odoslaný alebo práve odosielaný prehľad sa nedá vziať späť.", "Vypnúť") {
				disabling = true
				render()
				val context = applicationContext
				Thread {
					val saved = store.disable()
					if (saved) DigestWorker.cancel(context)
					runOnUiThread {
						if (isDestroyed || isFinishing) return@runOnUiThread
						disabling = false
						if (saved) { destination = ""; done(null) }
						else done("Nastavenie sa nepodarilo uložiť.")
					}
				}.start()
			}
		}
	}
	private fun choose() {
		busy = true
		error = null
		render()
		try {
			startActivityForResult(AccountPicker.newChooseAccountIntent(
				AccountPicker.AccountChooserOptions.Builder().setAllowableAccountsTypes(listOf("com.google")).build(),
			), ACCOUNT)
		} catch (_: Exception) { done("Výber účtu Google nie je dostupný.") }
	}
	private fun authorize(name: String) {
		account = name
		busy = true
		error = null
		render()
		Identity.getAuthorizationClient(this).authorize(DigestGoogle.request(name))
			.addOnSuccessListener(this) { result ->
				if (!busy || account != name) return@addOnSuccessListener
				val resolution = result.pendingIntent
				if (resolution == null) complete(result)
				else try { startIntentSenderForResult(resolution.intentSender, CONSENT, null, 0, 0, 0) }
				catch (_: Exception) { done("Súhlas Google sa nepodarilo otvoriť.") }
			}
			.addOnFailureListener(this) {
				if (busy && account == name) done("Gmail sa nepodarilo pripojiť. Skontroluj sieť a nastavenie Google OAuth.")
			}
	}
	override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
		super.onActivityResult(requestCode, resultCode, data)
		if (!busy || requestCode !in setOf(ACCOUNT, CONSENT)) return
		if (resultCode != RESULT_OK || data == null) { done("Prepojenie nebolo potvrdené."); return }
		try {
			if (requestCode == ACCOUNT) {
				val name = data.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
				if (name.isNullOrBlank()) done("Google účet nebol vybraný.") else authorize(name)
			} else complete(Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data))
		} catch (_: Exception) { done("Google nepotvrdil povolenie na odosielanie.") }
	}
	private fun complete(result: AuthorizationResult) {
		val selected = account
		if (selected == null || DigestGoogle.token(result) == null) {
			done("Google neposkytol povolenie na odosielanie pošty."); return
		}
		val success = try {
			reconnect?.let(store::reauthorize) ?: store.enable(destination, selected)
		} catch (_: Exception) { false }
		if (success) { DigestWorker.schedule(this); done(null) }
		else done("Nastavenie sa nepodarilo uložiť.")
	}
	private fun done(message: String?) {
		busy = false; account = null; reconnect = null; error = message; render()
	}
	private fun label(value: String, size: Float = 16f) {
		panel.addView(TextView(this).apply { text = value; textSize = size })
	}
	private fun button(value: String, action: () -> Unit) {
		panel.addView(Button(this).apply { text = value; setOnClickListener { action() } })
	}
	private fun confirm(title: String, message: String, yes: String, action: () -> Unit) {
		AlertDialog.Builder(this).setTitle(title).setMessage(message).setNegativeButton("Zrušiť", null)
			.setPositiveButton(yes) { _, _ -> action() }.show()
	}
	private companion object { const val ACCOUNT = 61; const val CONSENT = 62 }
}
