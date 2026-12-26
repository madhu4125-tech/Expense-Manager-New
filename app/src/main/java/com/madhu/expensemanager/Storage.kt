package com.madhu.expensemanager

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/*
 * Everything the app saves lives in one SharedPreferences file. The screen (ViewModel) and the
 * background SMS receiver both go through these functions under STORAGE_LOCK so concurrent
 * reads/writes never lose updates.
 */

private val STORAGE_LOCK = Any()

fun appPrefs(context: Context): SharedPreferences =
    context.applicationContext.getSharedPreferences("expenses", Context.MODE_PRIVATE)

fun readTransactions(prefs: SharedPreferences): List<Tx> = synchronized(STORAGE_LOCK) {
    readTransactionsUnlocked(prefs)
}

private fun readTransactionsUnlocked(prefs: SharedPreferences): List<Tx> = try {
    val arr = JSONArray(prefs.getString("transactions", "[]"))
    (0 until arr.length()).mapNotNull { txFromJson(arr.optJSONObject(it)) }.distinctBy { it.id }
} catch (e: Exception) {
    emptyList()
}

fun writeTransactions(prefs: SharedPreferences, list: List<Tx>, commit: Boolean = false) {
    synchronized(STORAGE_LOCK) {
        writeTransactionsUnlocked(prefs, list, commit)
    }
}

private fun writeTransactionsUnlocked(prefs: SharedPreferences, list: List<Tx>, commit: Boolean) {
    val arr = JSONArray()
    list.forEach { arr.put(it.toJson()) }
    val editor = prefs.edit().putString("transactions", arr.toString())
    if (commit) editor.commit() else editor.apply()
}

/** Atomically reads, transforms, and persists transactions; returns the updated list. */
fun mutateTransactions(
    prefs: SharedPreferences,
    commit: Boolean = false,
    transform: (List<Tx>) -> List<Tx>,
): List<Tx> = synchronized(STORAGE_LOCK) {
    val next = transform(readTransactionsUnlocked(prefs))
    writeTransactionsUnlocked(prefs, next, commit)
    next
}

/** Atomically removes a single transaction by id; returns the updated list. */
fun removeTransactionById(prefs: SharedPreferences, txId: Long, commit: Boolean = false): List<Tx> =
    mutateTransactions(prefs, commit) { list -> list.filter { it.id != txId } }

fun readCategories(prefs: SharedPreferences): List<Cat> = synchronized(STORAGE_LOCK) {
    try {
        val s = prefs.getString("categories", null)
        if (s != null) {
            val arr = JSONArray(s)
            val clean = (0 until arr.length()).mapNotNull { catFromJson(arr.optJSONObject(it)) }
            if (clean.isNotEmpty()) return@synchronized normalizeCats(clean)
        }
    } catch (e: Exception) {
        // fall through to defaults
    }
    normalizeCats(DEFAULT_CATS)
}

fun writeCategories(prefs: SharedPreferences, list: List<Cat>, commit: Boolean = false) {
    synchronized(STORAGE_LOCK) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        val editor = prefs.edit().putString("categories", arr.toString())
        if (commit) editor.commit() else editor.apply()
    }
}

/** keys of SMS that were already added, so the same message is never added twice */
fun readSmsKeys(prefs: SharedPreferences): Set<String> = synchronized(STORAGE_LOCK) {
    prefs.getStringSet("smsKeys", null)?.toSet() ?: emptySet()
}

/** merchant -> category choices remembered from earlier imports */
fun readSmsRules(prefs: SharedPreferences): Map<String, String> = synchronized(STORAGE_LOCK) {
    try {
        val o = JSONObject(prefs.getString("smsRules", "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.optString(it) }
    } catch (e: Exception) {
        emptyMap()
    }
}

/** Adds SMS-based transactions, remembers their keys and merchant->category choices. Returns the new transactions. */
fun appendSmsItems(
    prefs: SharedPreferences,
    items: List<SmsCandidate>,
    commit: Boolean = false,
): List<Tx> = synchronized(STORAGE_LOCK) {
    if (items.isEmpty()) return@synchronized emptyList()
    val existing = readTransactionsUnlocked(prefs)
    val cats = readCategories(prefs)
    val used = existing.map { it.id }.toMutableSet()
    var next = System.currentTimeMillis()
    val added = items.map { c ->
        while (next in used) next++
        used.add(next)
        val cat = cats.firstOrNull { it.name == c.catName } ?: cats.last()
        Tx(next, c.amount, c.type, cat.label, c.method, c.note.take(MAX_NOTE_LENGTH), c.dateMillis)
    }

    val arr = JSONArray()
    (added + existing).forEach { arr.put(it.toJson()) }

    val keys = (prefs.getStringSet("smsKeys", null)?.toSet() ?: emptySet()).toMutableSet()
    items.forEach { keys.add(it.key) }
    val rules = try {
        JSONObject(prefs.getString("smsRules", "{}") ?: "{}")
    } catch (e: Exception) {
        JSONObject()
    }
    items.forEach { c ->
        if (c.note.isNotBlank() && c.catName != OTHERS) {
            rules.put(c.note.lowercase().take(MAX_NOTE_LENGTH), c.catName)
        }
    }
    val editor = prefs.edit()
        .putString("transactions", arr.toString())
        .putStringSet("smsKeys", keys)
        .putString("smsRules", rules.toString())
    if (commit) editor.commit() else editor.apply()
    added
}
