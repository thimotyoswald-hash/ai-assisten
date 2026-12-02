package com.temanai.assistant.network

import com.temanai.assistant.data.ChatMessage
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

sealed class AiResponse {
    data class Success(val reply: String) : AiResponse()
    data class Failure(val message: String) : AiResponse()
}

object AiApiClient {

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .callTimeout(135, TimeUnit.SECONDS)
            .build()
    }

    fun sendChat(backendUrl: String, history: List<ChatMessage>): AiResponse {
        val normalized = normalizeHistoryForApi(history)
        if (normalized.isEmpty()) {
            return AiResponse.Failure("Pesannya belum terbaca nih. Coba ketik lagi ya!")
        }

        val payload = JSONObject().apply {
            put(
                "messages",
                JSONArray().apply {
                    for (item in normalized) {
                        put(
                            JSONObject().apply {
                                put("role", item.role)
                                put("text", item.text)
                            }
                        )
                    }
                }
            )
        }

        val request = try {
            Request.Builder()
                .url(backendUrl)
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .header("Accept", "application/json")
                .build()
        } catch (_: IllegalArgumentException) {
            return AiResponse.Failure(
                "Format URL backend tidak valid. Pastikan memakai https://... di pengaturan URL."
            )
        }

        return try {
            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val serverErr = extractErrorMessage(rawBody)
                    return AiResponse.Failure(
                        serverErr ?: "Server lagi bermasalah (kode ${response.code}). Coba sebentar lagi ya."
                    )
                }

                val json = JSONObject(rawBody)
                val reply = json.optString("reply").trim()
                if (reply.isEmpty()) {
                    AiResponse.Failure("Aku agak ngeblank barusan. Boleh diulang pertanyaannya?")
                } else {
                    AiResponse.Success(reply)
                }
            }
        } catch (_: UnknownHostException) {
            AiResponse.Failure(
                "Gagal terhubung ke server. Cek koneksi internet atau pastikan URL Vercel sudah benar."
            )
        } catch (_: SocketTimeoutException) {
            AiResponse.Failure(
                "Respon AI kali ini terlalu lama (timeout). Coba kirim pesan yang lebih singkat ya."
            )
        } catch (_: IOException) {
            AiResponse.Failure(
                "Koneksi terputus saat menghubungi server. Coba kirim ulang sebentar lagi ya."
            )
        } catch (_: Exception) {
            AiResponse.Failure(
                "Ada kendala membaca balasan dari server. Coba lagi sebentar ya."
            )
        }
    }

    private fun normalizeHistoryForApi(history: List<ChatMessage>): List<ChatMessage> {
        val cleaned = history.filter { it.text.isNotBlank() }
        if (cleaned.isEmpty()) return emptyList()

        // Vertex AI requires conversation contents to start with a user turn.
        val firstUserIdx = cleaned.indexOfFirst { it.role == ChatMessage.ROLE_USER }
        if (firstUserIdx == -1) return emptyList()

        val sliced = cleaned.drop(firstUserIdx)
        val merged = mutableListOf<ChatMessage>()
        for (msg in sliced) {
            val normalizedRole = if (msg.role == ChatMessage.ROLE_MODEL) {
                ChatMessage.ROLE_MODEL
            } else {
                ChatMessage.ROLE_USER
            }
            val last = merged.lastOrNull()
            if (last != null && last.role == normalizedRole) {
                merged[merged.lastIndex] = last.copy(
                    text = "${last.text}\n${msg.text.trim()}",
                    timestamp = msg.timestamp
                )
            } else {
                merged.add(msg.copy(role = normalizedRole, text = msg.text.trim()))
            }
        }
        return merged
    }

    private fun extractErrorMessage(rawBody: String): String? {
        if (rawBody.isBlank()) return null
        return try {
            JSONObject(rawBody).optString("error").trim().takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }
}
