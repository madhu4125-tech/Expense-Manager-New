package com.madhu.expensemanager

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import androidx.core.app.NotificationCompat

/** Wakes up whenever an SMS arrives (even if the app is closed) and adds bank alerts when auto-add is on. */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return

        // long messages arrive in several parts: join the parts that share a sender
        val bySender = LinkedHashMap<String, StringBuilder>()
        for (m in msgs) {
            bySender.getOrPut(m.originatingAddress ?: "") { StringBuilder() }.append(m.messageBody ?: "")
        }
        val now = System.currentTimeMillis()
        for ((sender, body) in bySender) {
            try {
                AutoCapture.handle(context.applicationContext, sender, body.toString(), now)
            } catch (e: Exception) {
                AutoCapture.recordStatus(context.applicationContext, sender, "Error: ${e.javaClass.simpleName}", now)
            }
        }
    }
}

/** "Undo" button on the notification: removes the transaction that was just added. */
class UndoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val txId = intent.getLongExtra("txId", -1L)
        if (txId > 0) {
            removeTransactionById(appPrefs(context), txId, commit = true)
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(intent.getIntExtra("notifId", 0))
    }
}

object AutoCapture {
    private const val CHANNEL = "captured_sms"
    const val PREF_LAST_SMS_STATUS = "lastSmsStatus"

    fun recordStatus(context: Context, sender: String, result: String, dateMillis: Long) {
        val safeSender = sender.trim().take(24).ifEmpty { "Unknown" }
        val fmtTime = java.time.Instant.ofEpochMilli(dateMillis)
            .atZone(zone)
            .format(java.time.format.DateTimeFormatter.ofPattern("d MMM, h:mm a", java.util.Locale.forLanguageTag("en-IN")))
        appPrefs(context).edit()
            .putString(PREF_LAST_SMS_STATUS, "$fmtTime · $safeSender · $result")
            .apply()
    }

    fun handle(context: Context, sender: String, body: String, dateMillis: Long) {
        val prefs = appPrefs(context)
        if (!prefs.getBoolean("smsAuto", false)) {
            recordStatus(context, sender, "Ignored (auto-add is off)", dateMillis)
            return
        }
        if (!isLikelyBankSender(sender)) {
            recordStatus(context, sender, "Ignored (personal/numeric sender)", dateMillis)
            return
        }

        val (p, reason) = parseSmsWithReason(body)
        if (p == null) {
            recordStatus(context, sender, reason, dateMillis)
            return
        }
        val key = smsKey(sender, body, dateMillis)
        val oldKey = legacySmsKey(sender, body, dateMillis)
        val existingKeys = readSmsKeys(prefs)
        if (key in existingKeys || oldKey in existingKeys) {
            recordStatus(context, sender, "Duplicate (already added)", dateMillis)
            return
        }

        val cats = readCategories(prefs)
        val cand = SmsCandidate(
            key = key,
            sender = sender,
            body = body.trim(),
            dateMillis = dateMillis,
            amount = p.amount,
            type = p.type,
            note = smsNote(p, sender),
            method = p.method,
            catName = suggestCategory(p, body, cats, readSmsRules(prefs)),
        )
        val tx = appendSmsItems(prefs, listOf(cand), commit = true).firstOrNull() ?: return
        val sign = if (tx.type == TxType.EXPENSE) "-" else "+"
        recordStatus(context, sender, "Added $sign${fmt(tx.amount)}", dateMillis)
        notifyAdded(context, tx, cats)
    }

    private fun notifyAdded(context: Context, tx: Tx, cats: List<Cat>) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL,
                "Captured SMS transactions",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            }
            nm.createNotificationChannel(channel)
            val id = (tx.id % Int.MAX_VALUE).toInt()
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

            val openIntent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val open = PendingIntent.getActivity(context, id, openIntent, flags)

            val undoIntent = Intent(context, UndoReceiver::class.java)
                .putExtra("txId", tx.id)
                .putExtra("notifId", id)
            val undo = PendingIntent.getBroadcast(context, id, undoIntent, flags)

            val cat = parseCat(tx.category, cats)
            val sign = if (tx.type == TxType.EXPENSE) "-" else "+"
            val title = sign + fmt(tx.amount) + if (tx.note.isNotEmpty()) " • " + tx.note else ""
            val text = "Added to ${cat.emoji} ${cat.name} via ${tx.method}. Tap to review."

            // Redacted version shown on the lock screen so amounts and merchants stay private.
            val publicVersion = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Expense captured")
                .setContentText("Unlock to view transaction details.")
                .build()

            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion)
                .setContentIntent(open)
                .setAutoCancel(true)
                .addAction(0, "Undo", undo)
                .build()
            nm.notify(id, n)
        } catch (e: Exception) {
            // notifications may be switched off; the transaction is already saved
        }
    }
}
