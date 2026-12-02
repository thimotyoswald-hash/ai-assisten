package com.temanai.assistant.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.temanai.assistant.data.ChatSessionRepository
import com.temanai.assistant.network.AiApiClient
import com.temanai.assistant.network.AiResponse
import com.temanai.assistant.notification.ChatNotificationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AiReplyWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val appContext = applicationContext
        val expectedEpoch = inputData.getLong(KEY_SESSION_EPOCH, -1L)

        if (expectedEpoch < 0L ||
            !ChatSessionRepository.isSessionActive(appContext) ||
            ChatSessionRepository.getSessionEpoch(appContext) != expectedEpoch
        ) {
            return Result.success()
        }

        val apiKey = ChatSessionRepository.getApiKey()
        if (apiKey.isEmpty()) {
            val setupMessage = "API key GEMINI_API_KEY belum disuntikkan saat build APK. Tambahkan secret GEMINI_API_KEY di GitHub Repository Settings lalu jalankan ulang workflow build APK."
            val updated = ChatSessionRepository.appendModelMessageIfSameEpoch(
                appContext,
                setupMessage,
                expectedEpoch
            )
            if (updated && ChatSessionRepository.isNotificationEnabled(appContext)) {
                ChatNotificationHelper.showChatNotification(appContext, alertOnce = true)
            }
            return Result.success()
        }

        val model = ChatSessionRepository.getGeminiModel()
        val history = ChatSessionRepository.getRecentMessagesForApi(appContext)
        val replyText = withContext(Dispatchers.IO) {
            when (val response = AiApiClient.sendChat(apiKey, model, history)) {
                is AiResponse.Success -> response.reply
                is AiResponse.Failure -> response.message
            }
        }

        val saved = ChatSessionRepository.appendModelMessageIfSameEpoch(
            appContext,
            replyText,
            expectedEpoch
        )
        if (saved && ChatSessionRepository.isNotificationEnabled(appContext)) {
            ChatNotificationHelper.showChatNotification(appContext, alertOnce = true)
        } else if (!saved) {
            ChatSessionRepository.clearTypingIfSameEpoch(appContext, expectedEpoch)
        }

        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "teman_ai_reply_work"
        private const val KEY_SESSION_EPOCH = "key_session_epoch"

        fun enqueue(context: Context, sessionEpoch: Long) {
            val input = Data.Builder()
                .putLong(KEY_SESSION_EPOCH, sessionEpoch)
                .build()

            val request = OneTimeWorkRequestBuilder<AiReplyWorker>()
                .setInputData(input)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun cancelPendingWork(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
        }
    }
}
