package com.temanai.assistant.network

import android.net.Uri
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

    private const val BASE_API_URL = "https://generativelanguage.googleapis.com/v1beta/models"
    private const val MAX_MESSAGE_CHARS = 4000

    private val SYSTEM_PROMPT = listOf(
        "Kamu adalah \"Teman AI\", asisten virtual yang berperan sebagai teman akrab, santai, hangat, dan suportif berbahasa Indonesia.",
        "Gunakan gaya bahasa Indonesia yang natural dan kasual (aku-kamu), tidak kaku, tidak menghakimi, dan terasa seperti sahabat dekat yang enak diajak ngobrol.",
        "Jawab dengan ringkas, jelas, dan nyaman dibaca langsung dari bar notifikasi HP (sekitar 1 sampai 4 kalimat, kecuali pengguna meminta penjelasan panjang).",
        "Perhatikan riwayat percakapan terakhir agar respons selalu nyambung dengan konteks."
    ).joinToString(" ")

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .callTimeout(135, TimeUnit.SECONDS)
            .build()
    }

    fun sendChat(
        apiKey: String,
        model: String,
        history: List<ChatMessage>
    ): AiResponse {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return AiResponse.Failure(
                "API key GEMINI_API_KEY belum tersedia di APK ini. Pastikan secret GEMINI_API_KEY sudah diisi di GitHub Actions sebelum build."
            )
        }

        val cleanModel = model.trim()
        if (cleanModel.isEmpty()) {
            return AiResponse.Failure("Nama model Gemini belum dikonfigurasi.")
        }

        val normalized = normalizeHistoryForApi(history)
        if (normalized.isEmpty()) {
            return AiResponse.Failure("Pesannya belum terbaca nih. Coba ketik lagi ya!")
        }

        val payload = JSONObject().apply {
            put(
                "system_instruction",
                JSONObject().apply {
                    put(
                        "parts",
                        JSONArray().apply {
                            put(JSONObject().apply { put("text", SYSTEM_PROMPT) })
                        }
                    )
                }
            )
            put(
                "contents",
                JSONArray().apply {
                    for (item in normalized) {
                        put(
                            JSONObject().apply {
                                put("role", item.role)
                                put(
                                    "parts",
                                    JSONArray().apply {
                                        put(JSONObject().apply { put("text", item.text) })
                                    }
                                )
                            }
                        )
                    }
                }
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.8)
                    put("topP", 0.95)
                    put("maxOutputTokens", 1024)
                }
            )
        }

        val endpoint = "$BASE_API_URL/${Uri.encode(cleanModel)}:generateContent"
        val request = try {
            Request.Builder()
                .url(endpoint)
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .header("Accept", "application/json")
                .header("x-goog-api-key", cleanKey)
                .build()
        } catch (_: IllegalArgumentException) {
            return AiResponse.Failure("Nama model Gemini tidak valid: $cleanModel")
        }

        return try {
            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return AiResponse.Failure(mapHttpError(response.code, cleanModel, rawBody))
                }

                val json = JSONObject(rawBody)
                val reply = extractReplyText(json)
                if (reply.isNotEmpty()) {
                    AiResponse.Success(reply)
                } else {
                    val finishReason = json.optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optString("finishReason")
                        .orEmpty()
                    if (finishReason == "SAFETY") {
                        AiResponse.Failure(
                            "Maaf ya, topik barusan kena filter keamanan sistem. Coba bahas dari sudut pandang lain yuk."
                        )
                    } else {
                        AiResponse.Failure("Aku agak ngeblank barusan. Boleh diulang pertanyaannya?")
                    }
                }
            }
        } catch (_: UnknownHostException) {
            AiResponse.Failure(
                "Gagal terhubung ke Google AI Studio. Cek koneksi internetmu lalu kirim ulang ya."
            )
        } catch (_: SocketTimeoutException) {
            AiResponse.Failure(
                "Respon AI kali ini terlalu lama (timeout). Coba kirim pesan yang lebih singkat ya."
            )
        } catch (_: IOException) {
            AiResponse.Failure(
                "Koneksi terputus saat menghubungi Google AI Studio. Coba kirim ulang sebentar lagi ya."
            )
        } catch (_: Exception) {
            AiResponse.Failure(
                "Ada kendala membaca balasan dari Google AI Studio. Coba lagi sebentar ya."
            )
        }
    }

    private fun normalizeHistoryForApi(history: List<ChatMessage>): List<ChatMessage> {
        val cleaned = history.filter { it.text.isNotBlank() }
        if (cleaned.isEmpty()) return emptyList()

        // Gemini API expects conversation contents to begin with a user turn.
        val firstUserIdx = cleaned.indexOfFirst { it.role == ChatMessage.ROLE_USER }
        if (firstUserIdx == -1) return emptyList()

        val sliced = cleaned.drop(firstUserIdx)
        val merged = mutableListOf<ChatMessage>()
        for (msg in sliced) {
            val trimmedText = msg.text.trim().let {
                if (it.length > MAX_MESSAGE_CHARS) it.take(MAX_MESSAGE_CHARS) else it
            }
            val normalizedRole = if (msg.role == ChatMessage.ROLE_MODEL) {
                ChatMessage.ROLE_MODEL
            } else {
                ChatMessage.ROLE_USER
            }
            val last = merged.lastOrNull()
            if (last != null && last.role == normalizedRole) {
                merged[merged.lastIndex] = last.copy(
                    text = "${last.text}\n$trimmedText",
                    timestamp = msg.timestamp
                )
            } else {
                merged.add(msg.copy(role = normalizedRole, text = trimmedText))
            }
        }
        return merged
    }

    private fun extractReplyText(json: JSONObject): String {
        val parts = json.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?: return ""

        val builder = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            if (part.optBoolean("thought", false)) continue
            val text = part.optString("text")
            if (text.isNotEmpty()) {
                if (builder.isNotEmpty()) builder.append('\n')
                builder.append(text)
            }
        }
        return builder.toString().trim()
    }

    private fun mapHttpError(code: Int, model: String, rawBody: String): String {
        val upstreamDetail = extractErrorDetail(rawBody)
        return when (code) {
            400 -> {
                if (upstreamDetail.contains("API key", ignoreCase = true)) {
                    "API key Google AI Studio tidak valid. Periksa secret GEMINI_API_KEY di GitHub."
                } else {
                    "Permintaan ditolak oleh Gemini ($code). Coba cek kembali pesanmu."
                }
            }
            401, 403 -> "API key Google AI Studio ditolak atau belum punya izin akses. Periksa key di aistudio.google.com/api-keys."
            404 -> "Model '$model' tidak ditemukan atau tidak aktif untuk key ini. Coba set variabel GEMINI_MODEL ke model aktif (misalnya gemini-3-pro-preview atau gemini-2.5-flash)."
            429 -> "Kuota atau rate limit Google AI Studio lagi penuh nih. Tunggu sebentar lalu coba lagi ya."
            else -> "Layanan Gemini lagi bermasalah (kode $code). Coba sebentar lagi ya."
        }
    }

    private fun extractErrorDetail(rawBody: String): String {
        if (rawBody.isBlank()) return ""
        return try {
            JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
        } catch (_: Exception) {
            ""
        }
    }
}
