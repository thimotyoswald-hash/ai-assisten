package com.temanai.assistant.data

import android.content.Context
import android.content.SharedPreferences
import com.temanai.assistant.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object ChatSessionRepository {

    const val PREFS_NAME = "teman_ai_prefs"
    private const val KEY_MESSAGES = "chat_messages_json"
    private const val KEY_SESSION_ACTIVE = "session_active"
    private const val KEY_NOTIFICATION_ENABLED = "notification_enabled"
    private const val KEY_IS_TYPING = "is_typing"
    private const val KEY_SESSION_EPOCH = "session_epoch"
    private const val KEY_CUSTOM_BACKEND_URL = "custom_backend_url"

    private const val MAX_STORED_MESSAGES = 20
    private const val MAX_API_HISTORY_MESSAGES = 12
    private const val PLACEHOLDER_MARKER = "GANTI-DENGAN-URL-VERCEL-ANDA"

    private val lock = Any()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun registerListener(
        context: Context,
        listener: SharedPreferences.OnSharedPreferenceChangeListener
    ) {
        prefs(context).registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(
        context: Context,
        listener: SharedPreferences.OnSharedPreferenceChangeListener
    ) {
        prefs(context).unregisterOnSharedPreferenceChangeListener(listener)
    }

    fun isSessionActive(context: Context): Boolean = synchronized(lock) {
        prefs(context).getBoolean(KEY_SESSION_ACTIVE, false)
    }

    fun isNotificationEnabled(context: Context): Boolean = synchronized(lock) {
        prefs(context).getBoolean(KEY_NOTIFICATION_ENABLED, false)
    }

    fun isTyping(context: Context): Boolean = synchronized(lock) {
        prefs(context).getBoolean(KEY_IS_TYPING, false)
    }

    fun getSessionEpoch(context: Context): Long = synchronized(lock) {
        prefs(context).getLong(KEY_SESSION_EPOCH, 0L)
    }

    fun getMessages(context: Context): List<ChatMessage> = synchronized(lock) {
        readMessagesLocked(prefs(context))
    }

    fun getRecentMessagesForApi(context: Context): List<ChatMessage> = synchronized(lock) {
        val all = readMessagesLocked(prefs(context))
        if (all.size <= MAX_API_HISTORY_MESSAGES) {
            all
        } else {
            all.takeLast(MAX_API_HISTORY_MESSAGES)
        }
    }

    fun activateNotificationSession(context: Context): Long = synchronized(lock) {
        val sp = prefs(context)
        val currentMessages = readMessagesLocked(sp).toMutableList()
        if (currentMessages.isEmpty()) {
            currentMessages.add(
                ChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = ChatMessage.ROLE_MODEL,
                    text = "Hai! Aku Teman AI. Lagi ngapain nih? Santai aja kalau mau curhat, cerita, atau nanya apa pun — langsung balas dari notifikasi ini ya!",
                    timestamp = System.currentTimeMillis()
                )
            )
        }
        val epoch = sp.getLong(KEY_SESSION_EPOCH, 0L)
        sp.edit()
            .putString(KEY_MESSAGES, encodeMessages(currentMessages))
            .putBoolean(KEY_SESSION_ACTIVE, true)
            .putBoolean(KEY_NOTIFICATION_ENABLED, true)
            .putBoolean(KEY_IS_TYPING, false)
            .putLong(KEY_SESSION_EPOCH, epoch)
            .commit()
        epoch
    }

    fun appendUserMessage(
        context: Context,
        text: String,
        ensureNotificationFlag: Boolean = false
    ): Pair<ChatMessage, Long> = synchronized(lock) {
        val sp = prefs(context)
        val updated = readMessagesLocked(sp).toMutableList()
        val message = ChatMessage(
            id = UUID.randomUUID().toString(),
            role = ChatMessage.ROLE_USER,
            text = text,
            timestamp = System.currentTimeMillis()
        )
        updated.add(message)
        val trimmed = if (updated.size > MAX_STORED_MESSAGES) {
            updated.takeLast(MAX_STORED_MESSAGES)
        } else {
            updated
        }
        val epoch = sp.getLong(KEY_SESSION_EPOCH, 0L)
        val editor = sp.edit()
            .putString(KEY_MESSAGES, encodeMessages(trimmed))
            .putBoolean(KEY_SESSION_ACTIVE, true)
            .putBoolean(KEY_IS_TYPING, true)
            .putLong(KEY_SESSION_EPOCH, epoch)
        if (ensureNotificationFlag) {
            editor.putBoolean(KEY_NOTIFICATION_ENABLED, true)
        }
        editor.commit()
        message to epoch
    }

    fun appendModelMessageIfSameEpoch(
        context: Context,
        text: String,
        expectedEpoch: Long
    ): Boolean = synchronized(lock) {
        val sp = prefs(context)
        val currentEpoch = sp.getLong(KEY_SESSION_EPOCH, 0L)
        val active = sp.getBoolean(KEY_SESSION_ACTIVE, false)
        if (!active || currentEpoch != expectedEpoch) {
            return@synchronized false
        }

        val updated = readMessagesLocked(sp).toMutableList()
        updated.add(
            ChatMessage(
                id = UUID.randomUUID().toString(),
                role = ChatMessage.ROLE_MODEL,
                text = text,
                timestamp = System.currentTimeMillis()
            )
        )
        val trimmed = if (updated.size > MAX_STORED_MESSAGES) {
            updated.takeLast(MAX_STORED_MESSAGES)
        } else {
            updated
        }
        sp.edit()
            .putString(KEY_MESSAGES, encodeMessages(trimmed))
            .putBoolean(KEY_IS_TYPING, false)
            .commit()
        true
    }

    fun clearTypingIfSameEpoch(context: Context, expectedEpoch: Long) = synchronized(lock) {
        val sp = prefs(context)
        if (sp.getLong(KEY_SESSION_EPOCH, 0L) == expectedEpoch) {
            sp.edit().putBoolean(KEY_IS_TYPING, false).commit()
        }
    }

    fun markNotificationDismissed(context: Context) = synchronized(lock) {
        prefs(context).edit()
            .putBoolean(KEY_NOTIFICATION_ENABLED, false)
            .commit()
    }

    fun clearSession(context: Context) = synchronized(lock) {
        val sp = prefs(context)
        val nextEpoch = sp.getLong(KEY_SESSION_EPOCH, 0L) + 1L
        sp.edit()
            .remove(KEY_MESSAGES)
            .putBoolean(KEY_SESSION_ACTIVE, false)
            .putBoolean(KEY_NOTIFICATION_ENABLED, false)
            .putBoolean(KEY_IS_TYPING, false)
            .putLong(KEY_SESSION_EPOCH, nextEpoch)
            .commit()
    }

    fun getBackendUrl(context: Context): String = synchronized(lock) {
        val custom = prefs(context).getString(KEY_CUSTOM_BACKEND_URL, null)?.trim().orEmpty()
        custom.ifEmpty { BuildConfig.BACKEND_URL }
    }

    fun setCustomBackendUrl(context: Context, url: String?) = synchronized(lock) {
        val cleaned = url?.trim().orEmpty()
        val editor = prefs(context).edit()
        if (cleaned.isEmpty()) {
            editor.remove(KEY_CUSTOM_BACKEND_URL)
        } else {
            editor.putString(KEY_CUSTOM_BACKEND_URL, cleaned)
        }
        editor.commit()
    }

    fun isPlaceholderBackendUrl(url: String): Boolean {
        return url.isBlank() || url.contains(PLACEHOLDER_MARKER, ignoreCase = true)
    }

    private fun readMessagesLocked(sp: SharedPreferences): List<ChatMessage> {
        val raw = sp.getString(KEY_MESSAGES, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val role = obj.optString("role")
                    val text = obj.optString("text")
                    if (role.isNotBlank() && text.isNotBlank()) {
                        add(
                            ChatMessage(
                                id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                                role = role,
                                text = text,
                                timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeMessages(messages: List<ChatMessage>): String {
        val array = JSONArray()
        for (msg in messages) {
            array.put(
                JSONObject().apply {
                    put("id", msg.id)
                    put("role", msg.role)
                    put("text", msg.text)
                    put("timestamp", msg.timestamp)
                }
            )
        }
        return array.toString()
    }
}
