package com.temanai.assistant.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.temanai.assistant.MainActivity
import com.temanai.assistant.R
import com.temanai.assistant.data.ChatSessionRepository
import com.temanai.assistant.receiver.ChatActionReceiver

object ChatNotificationHelper {

    const val CHANNEL_ID = "teman_ai_chat_channel"
    const val NOTIFICATION_ID = 11101

    const val ACTION_REPLY = "com.temanai.assistant.ACTION_REPLY"
    const val ACTION_CLOSE = "com.temanai.assistant.ACTION_CLOSE"
    const val ACTION_DISMISSED = "com.temanai.assistant.ACTION_DISMISSED"
    const val KEY_TEXT_REPLY = "key_text_reply"

    const val CMD_ACTIVATE = "111"
    const val CMD_CLOSE = "222"

    private const val REQUEST_CODE_OPEN_APP = 1001
    private const val REQUEST_CODE_REPLY = 1002
    private const val REQUEST_CODE_CLOSE = 1003
    private const val REQUEST_CODE_DISMISSED = 1004
    private const val MAX_MESSAGES_IN_NOTIFICATION = 8

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notification_channel_desc)
            setShowBadge(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun showChatNotification(context: Context, alertOnce: Boolean = true): Boolean {
        if (!hasNotificationPermission(context)) {
            return false
        }
        ensureNotificationChannel(context)

        val userPerson = Person.Builder()
            .setName(context.getString(R.string.user_display_name))
            .setKey("teman_ai_user")
            .build()

        val botPerson = Person.Builder()
            .setName(context.getString(R.string.notification_conversation_title))
            .setKey("teman_ai_bot")
            .setBot(true)
            .build()

        val style = NotificationCompat.MessagingStyle(userPerson)
            .setConversationTitle(context.getString(R.string.notification_conversation_title))
            .setGroupConversation(false)

        val recentMessages = ChatSessionRepository.getMessages(context)
            .takeLast(MAX_MESSAGES_IN_NOTIFICATION)

        for (msg in recentMessages) {
            val sender = if (msg.isFromUser) userPerson else botPerson
            style.addMessage(msg.text, msg.timestamp, sender)
        }

        val isTyping = ChatSessionRepository.isTyping(context)
        if (isTyping) {
            style.addMessage(
                context.getString(R.string.notification_typing_status),
                System.currentTimeMillis(),
                botPerson
            )
        }

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Android 14+ requires explicit Intent when PendingIntent uses FLAG_MUTABLE for RemoteInput.
        val replyIntent = Intent(context, ChatActionReceiver::class.java).apply {
            action = ACTION_REPLY
        }
        val replyMutableFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else {
            0
        }
        val replyPendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_REPLY,
            replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or replyMutableFlag
        )

        val remoteInput = RemoteInput.Builder(KEY_TEXT_REPLY)
            .setLabel(context.getString(R.string.notification_reply_hint))
            .build()

        val replyAction = NotificationCompat.Action.Builder(
            R.drawable.ic_send,
            context.getString(R.string.notification_reply_action),
            replyPendingIntent
        )
            .addRemoteInput(remoteInput)
            .setAllowGeneratedReplies(false)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .build()

        val closeIntent = Intent(context, ChatActionReceiver::class.java).apply {
            action = ACTION_CLOSE
        }
        val closePendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_CLOSE,
            closeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val closeAction = NotificationCompat.Action.Builder(
            R.drawable.ic_close,
            context.getString(R.string.notification_close_action),
            closePendingIntent
        ).build()

        val dismissedIntent = Intent(context, ChatActionReceiver::class.java).apply {
            action = ACTION_DISMISSED
        }
        val dismissedPendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_DISMISSED,
            dismissedIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val fallbackContentText = when {
            isTyping -> context.getString(R.string.notification_typing_status)
            recentMessages.isNotEmpty() -> recentMessages.last().text
            else -> context.getString(R.string.app_subtitle)
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_chat_notification)
            .setColor(ContextCompat.getColor(context, R.color.accent_primary))
            .setContentTitle(context.getString(R.string.notification_conversation_title))
            .setContentText(fallbackContentText)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openAppPendingIntent)
            .setDeleteIntent(dismissedPendingIntent)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(alertOnce)
            .addAction(replyAction)
            .addAction(closeAction)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun dismissNotification(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }
}
