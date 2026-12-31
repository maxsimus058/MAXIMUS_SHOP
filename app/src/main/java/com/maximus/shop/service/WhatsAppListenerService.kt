package com.maximus.shop.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.maximus.shop.MainActivity
import com.maximus.shop.R
import com.maximus.shop.data.ShopRepository
import com.maximus.shop.parser.ShoppingParser
import com.maximus.shop.update.RulesManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class WhatsAppListenerService : NotificationListenerService() {

    companion object {
        private val WHATSAPP_PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")
        private const val CHANNEL_ID = "maximus_shop_list_channel"
        private const val NOTIF_ID = 5051
        private val recentHashes = LinkedHashMap<String, Long>()

        // System/media placeholder messages in WhatsApp (Russian/English/Hebrew)
        private val ignoredSystemPatterns = listOf(
            "фото", "видео", "голосовое сообщение", "аудио", "стикер", "гифка",
            "документ", "контакт", "местоположение", "пропущенный", "вы удалили",
            "данное сообщение было удалено", "ожидает сообщение", "входящий звонок",
            "photo", "video", "voice message", "sticker", "gif", "missed voice call",
            "missed video call", "this message was deleted",
            "תמונה", "סרטון", "הודעה קולית", "מדבקה", "שיחה שלא נענתה", "הודעה זו נמחקה"
        )
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (sbn.packageName !in WHATSAPP_PACKAGES) return

        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim().orEmpty()

        ShopRepository.init(applicationContext)
        RulesManager.loadCached(applicationContext)
        val currentState = ShopRepository.state.value

        val isGroupChat = (conversationTitle.isNotBlank() && conversationTitle != title) || title.contains(":")
        if (isGroupChat && !currentState.allowGroups) return

        val senderCandidate = if (title.contains(":")) title.substringAfter(":").trim() else title
        if (!ShoppingParser.matchesTrustedContact(senderCandidate, currentState.contacts)) return

        // Read all messages from MessagingStyle (EXTRA_MESSAGES) so burst messages aren't dropped!
        val candidateTexts = extractCandidateMessages(extras)
        if (candidateTexts.isEmpty()) return

        val now = System.currentTimeMillis()
        val allParsed = linkedSetOf<String>()

        for (rawText in candidateTexts) {
            if (isSystemOrMediaPlaceholder(rawText)) continue
            val hashKey = "${ShoppingParser.normalizeContact(senderCandidate)}::${rawText.lowercase()}"
            val alreadySeen = synchronized(recentHashes) {
                val it = recentHashes.entries.iterator()
                while (it.hasNext()) {
                    if (now - it.next().value > 180_000L) it.remove()
                }
                if (recentHashes.containsKey(hashKey)) {
                    true
                } else {
                    recentHashes[hashKey] = now
                    false
                }
            }
            if (alreadySeen) continue

            val parsed = ShoppingParser.parseItems(rawText, requireHeuristic = true)
            allParsed.addAll(parsed)
        }

        if (allParsed.isEmpty()) return

        val added = ShopRepository.addItems(
            context = applicationContext,
            names = allParsed.toList(),
            source = senderCandidate,
            markAsNew = true
        )

        if (added > 0) {
            val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now))
            ShopRepository.setLastInterceptInfo(
                applicationContext,
                "$timeStr • $senderCandidate (+$added)"
            )
            showShoppingNotification(senderCandidate, added, allParsed.take(4).joinToString(", "))
        }
    }

    private fun extractCandidateMessages(extras: Bundle): List<String> {
        val out = mutableListOf<String>()
        try {
            @Suppress("DEPRECATION")
            val arr = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            if (arr != null && arr.isNotEmpty()) {
                for (p in arr.takeLast(6)) {
                    if (p is Bundle) {
                        val t = p.getCharSequence("text")?.toString()?.trim().orEmpty()
                        if (t.isNotBlank()) out.add(t)
                    }
                }
            }
        } catch (_: Exception) { }

        if (out.isEmpty()) {
            val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            val plainText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            val text = (bigText ?: plainText).orEmpty().trim()
            if (text.isNotBlank()) out.add(text)
        }
        return out
    }

    private fun isSystemOrMediaPlaceholder(text: String): Boolean {
        val lower = text.trim().lowercase()
        if (lower.length < 2) return true
        // Ignore pure emoji / symbol lines (e.g. heart sticker)
        if (lower.none { it.isLetter() }) return true
        if (ignoredSystemPatterns.any { lower == it || lower.startsWith(it) && lower.length < it.length + 12 }) {
            return true
        }
        return false
    }

    private fun showShoppingNotification(sender: String, count: Int, preview: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Списки покупок",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Уведомления о новых списках покупок из WhatsApp"
            }
            manager.createNotificationChannel(channel)
        }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Новый список от $sender (+$count)")
            .setContentText(preview)
            .setStyle(NotificationCompat.BigTextStyle().bigText(preview))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        manager.notify(NOTIF_ID, notif)
    }
}
