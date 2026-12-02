package com.temanai.assistant.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.temanai.assistant.data.ChatSessionRepository
import com.temanai.assistant.notification.ChatNotificationHelper
import com.temanai.assistant.worker.AiReplyWorker

class ChatActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appContext = context.applicationContext

        when (action) {
            ChatNotificationHelper.ACTION_CLOSE -> {
                closeAndClearSession(appContext)
            }

            ChatNotificationHelper.ACTION_DISMISSED -> {
                ChatSessionRepository.markNotificationDismissed(appContext)
            }

            ChatNotificationHelper.ACTION_REPLY -> {
                val replyText = RemoteInput.getResultsFromIntent(intent)
                    ?.getCharSequence(ChatNotificationHelper.KEY_TEXT_REPLY)
                    ?.toString()
                    ?.trim()
                    .orEmpty()

                if (replyText.isEmpty()) {
                    if (ChatSessionRepository.isNotificationEnabled(appContext)) {
                        ChatNotificationHelper.showChatNotification(appContext, alertOnce = true)
                    }
                    return
                }

                when (replyText) {
                    ChatNotificationHelper.CMD_CLOSE -> {
                        closeAndClearSession(appContext)
                    }

                    ChatNotificationHelper.CMD_ACTIVATE -> {
                        ChatSessionRepository.activateNotificationSession(appContext)
                        ChatNotificationHelper.showChatNotification(appContext, alertOnce = true)
                    }

                    else -> {
                        val (_, epoch) = ChatSessionRepository.appendUserMessage(
                            context = appContext,
                            text = replyText,
                            ensureNotificationFlag = true
                        )
                        // Immediately clear RemoteInput spinner and display "Sedang mengetik...".
                        ChatNotificationHelper.showChatNotification(appContext, alertOnce = true)
                        AiReplyWorker.enqueue(appContext, epoch)
                    }
                }
            }
        }
    }

    private fun closeAndClearSession(context: Context) {
        AiReplyWorker.cancelPendingWork(context)
        ChatSessionRepository.clearSession(context)
        ChatNotificationHelper.dismissNotification(context)
    }
}
