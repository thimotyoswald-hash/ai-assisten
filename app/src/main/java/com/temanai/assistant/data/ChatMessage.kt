package com.temanai.assistant.data

data class ChatMessage(
    val id: String,
    val role: String,
    val text: String,
    val timestamp: Long
) {
    val isFromUser: Boolean
        get() = role == ROLE_USER

    companion object {
        const val ROLE_USER = "user"
        const val ROLE_MODEL = "model"
    }
}
