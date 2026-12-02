package com.temanai.assistant.ui

import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.temanai.assistant.R
import com.temanai.assistant.data.ChatMessage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ChatAdapter : RecyclerView.Adapter<ChatAdapter.MessageViewHolder>() {

    private val items = mutableListOf<ChatMessage>()
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.forLanguageTag("id-ID"))

    fun submitList(messages: List<ChatMessage>) {
        items.clear()
        items.addAll(messages)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MessageViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_chat_message, parent, false)
        return MessageViewHolder(view)
    }

    override fun onBindViewHolder(holder: MessageViewHolder, position: Int) {
        holder.bind(items[position], timeFormat)
    }

    override fun getItemCount(): Int = items.size

    class MessageViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val messageRow: LinearLayout = itemView.findViewById(R.id.messageRow)
        private val bubbleContainer: LinearLayout = itemView.findViewById(R.id.bubbleContainer)
        private val senderLabel: TextView = itemView.findViewById(R.id.senderLabel)
        private val messageText: TextView = itemView.findViewById(R.id.messageText)
        private val timeText: TextView = itemView.findViewById(R.id.timeText)

        fun bind(message: ChatMessage, timeFormat: SimpleDateFormat) {
            val ctx = itemView.context
            messageText.text = message.text
            timeText.text = timeFormat.format(Date(message.timestamp))

            if (message.isFromUser) {
                messageRow.gravity = Gravity.END
                bubbleContainer.setBackgroundResource(R.drawable.bg_bubble_user)
                senderLabel.text = ctx.getString(R.string.user_display_name)
                val userTextColor = ContextCompat.getColor(ctx, R.color.text_on_user_bubble)
                senderLabel.setTextColor(userTextColor)
                messageText.setTextColor(userTextColor)
                timeText.setTextColor(userTextColor)
                timeText.alpha = 0.8f
            } else {
                messageRow.gravity = Gravity.START
                bubbleContainer.setBackgroundResource(R.drawable.bg_bubble_bot)
                senderLabel.text = ctx.getString(R.string.notification_conversation_title)
                senderLabel.setTextColor(ContextCompat.getColor(ctx, R.color.accent_primary))
                messageText.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                timeText.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                timeText.alpha = 1f
            }
        }
    }
}
