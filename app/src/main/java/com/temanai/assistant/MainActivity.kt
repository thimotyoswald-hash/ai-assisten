package com.temanai.assistant

import android.Manifest
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.temanai.assistant.data.ChatSessionRepository
import com.temanai.assistant.notification.ChatNotificationHelper
import com.temanai.assistant.ui.ChatAdapter
import com.temanai.assistant.worker.AiReplyWorker

class MainActivity : AppCompatActivity() {

    private lateinit var statusBadge: TextView
    private lateinit var permissionCard: LinearLayout
    private lateinit var grantPermissionButton: Button
    private lateinit var activate111Button: Button
    private lateinit var close222Button: Button
    private lateinit var toggleUrlSettingsButton: TextView
    private lateinit var backendPanel: LinearLayout
    private lateinit var backendUrlInput: EditText
    private lateinit var saveUrlButton: Button
    private lateinit var resetUrlButton: Button
    private lateinit var chatRecyclerView: RecyclerView
    private lateinit var emptyStateText: TextView
    private lateinit var typingIndicatorText: TextView
    private lateinit var commandInput: EditText
    private lateinit var sendButton: Button

    private val chatAdapter = ChatAdapter()
    private var pendingActivateNotification = false

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        runOnUiThread {
            refreshUi()
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (pendingActivateNotification) {
                pendingActivateNotification = false
                activateChatNotification()
            }
        } else {
            pendingActivateNotification = false
            Toast.makeText(
                this,
                "Izin notifikasi ditolak. Aktifkan di Pengaturan agar 111 bisa tampil.",
                Toast.LENGTH_LONG
            ).show()
        }
        refreshUi()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        ChatNotificationHelper.ensureNotificationChannel(this)
        bindViews()
        setupInsets()
        setupRecyclerView()
        setupListeners()

        backendUrlInput.setText(ChatSessionRepository.getBackendUrl(this))
        refreshUi()
    }

    override fun onStart() {
        super.onStart()
        ChatSessionRepository.registerListener(this, prefsListener)
        refreshUi()
    }

    override fun onStop() {
        ChatSessionRepository.unregisterListener(this, prefsListener)
        super.onStop()
    }

    private fun bindViews() {
        statusBadge = findViewById(R.id.statusBadge)
        permissionCard = findViewById(R.id.permissionCard)
        grantPermissionButton = findViewById(R.id.grantPermissionButton)
        activate111Button = findViewById(R.id.activate111Button)
        close222Button = findViewById(R.id.close222Button)
        toggleUrlSettingsButton = findViewById(R.id.toggleUrlSettingsButton)
        backendPanel = findViewById(R.id.backendPanel)
        backendUrlInput = findViewById(R.id.backendUrlInput)
        saveUrlButton = findViewById(R.id.saveUrlButton)
        resetUrlButton = findViewById(R.id.resetUrlButton)
        chatRecyclerView = findViewById(R.id.chatRecyclerView)
        emptyStateText = findViewById(R.id.emptyStateText)
        typingIndicatorText = findViewById(R.id.typingIndicatorText)
        commandInput = findViewById(R.id.commandInput)
        commandInput.setHorizontallyScrolling(false)
        commandInput.maxLines = 4
        sendButton = findViewById(R.id.sendButton)
    }

    private fun setupInsets() {
        val root = findViewById<View>(R.id.rootContainer)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val systemAndIme = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            view.setPadding(
                systemAndIme.left,
                systemAndIme.top,
                systemAndIme.right,
                systemAndIme.bottom
            )
            insets
        }
    }

    private fun setupRecyclerView() {
        chatRecyclerView.layoutManager = LinearLayoutManager(this).apply {
            stackFromEnd = true
        }
        chatRecyclerView.adapter = chatAdapter
    }

    private fun setupListeners() {
        sendButton.setOnClickListener {
            handleInputSubmission()
        }

        commandInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                handleInputSubmission()
                true
            } else {
                false
            }
        }

        activate111Button.setOnClickListener {
            requestActivateNotification()
        }

        close222Button.setOnClickListener {
            closeAndClearSession()
        }

        grantPermissionButton.setOnClickListener {
            requestNotificationPermission(activateAfterGrant = false)
        }

        toggleUrlSettingsButton.setOnClickListener {
            backendPanel.visibility = if (backendPanel.visibility == View.VISIBLE) {
                View.GONE
            } else {
                backendUrlInput.setText(ChatSessionRepository.getBackendUrl(this))
                View.VISIBLE
            }
        }

        saveUrlButton.setOnClickListener {
            saveBackendUrl()
        }

        resetUrlButton.setOnClickListener {
            ChatSessionRepository.setCustomBackendUrl(this, null)
            backendUrlInput.setText(BuildConfig.BACKEND_URL)
            refreshUi()
            Toast.makeText(this, "URL backend dikembalikan ke default BuildConfig.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleInputSubmission() {
        val rawText = commandInput.text?.toString()?.trim().orEmpty()
        if (rawText.isEmpty()) return
        commandInput.setText("")

        when (rawText) {
            ChatNotificationHelper.CMD_ACTIVATE -> {
                requestActivateNotification()
            }

            ChatNotificationHelper.CMD_CLOSE -> {
                closeAndClearSession()
            }

            else -> {
                val (_, epoch) = ChatSessionRepository.appendUserMessage(this, rawText)
                if (ChatSessionRepository.isNotificationEnabled(this)) {
                    ChatNotificationHelper.showChatNotification(this, alertOnce = true)
                }
                AiReplyWorker.enqueue(this, epoch)
                refreshUi()
            }
        }
    }

    private fun requestActivateNotification() {
        if (ChatNotificationHelper.hasNotificationPermission(this)) {
            activateChatNotification()
        } else {
            requestNotificationPermission(activateAfterGrant = true)
        }
    }

    private fun requestNotificationPermission(activateAfterGrant: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            if (activateAfterGrant) activateChatNotification()
            return
        }
        pendingActivateNotification = activateAfterGrant
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun activateChatNotification() {
        ChatSessionRepository.activateNotificationSession(this)
        val shown = ChatNotificationHelper.showChatNotification(this, alertOnce = false)
        refreshUi()
        if (shown) {
            Toast.makeText(
                this,
                "Notifikasi Teman AI muncul! Cek bar notifikasi untuk balas langsung.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun closeAndClearSession() {
        AiReplyWorker.cancelPendingWork(this)
        ChatSessionRepository.clearSession(this)
        ChatNotificationHelper.dismissNotification(this)
        refreshUi()
        Toast.makeText(
            this,
            "Notifikasi ditutup & sesi obrolan dibersihkan.",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun saveBackendUrl() {
        val raw = backendUrlInput.text?.toString()?.trim().orEmpty()
        if (!raw.startsWith("https://", ignoreCase = true)) {
            Toast.makeText(
                this,
                "Gunakan URL HTTPS yang valid (contoh: https://nama-project.vercel.app/api/chat).",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val parsed = Uri.parse(raw)
        val host = parsed.host.orEmpty()
        if (host.isEmpty()) {
            Toast.makeText(this, "Host URL tidak valid.", Toast.LENGTH_SHORT).show()
            return
        }

        val normalizedUrl = if (parsed.path.isNullOrBlank() || parsed.path == "/") {
            parsed.buildUpon().path("/api/chat").build().toString()
        } else {
            raw
        }

        ChatSessionRepository.setCustomBackendUrl(this, normalizedUrl)
        backendUrlInput.setText(normalizedUrl)
        backendPanel.visibility = View.GONE
        refreshUi()
        Toast.makeText(this, "URL backend tersimpan.", Toast.LENGTH_SHORT).show()
    }

    private fun refreshUi() {
        val hasPermission = ChatNotificationHelper.hasNotificationPermission(this)
        permissionCard.visibility = if (hasPermission) View.GONE else View.VISIBLE

        val messages = ChatSessionRepository.getMessages(this)
        val isTyping = ChatSessionRepository.isTyping(this)
        val isNotifActive = ChatSessionRepository.isNotificationEnabled(this)
        val isSessionActive = ChatSessionRepository.isSessionActive(this)

        chatAdapter.submitList(messages)
        if (messages.isEmpty()) {
            emptyStateText.visibility = View.VISIBLE
            chatRecyclerView.visibility = View.GONE
        } else {
            emptyStateText.visibility = View.GONE
            chatRecyclerView.visibility = View.VISIBLE
            chatRecyclerView.scrollToPosition(messages.size - 1)
        }

        typingIndicatorText.visibility = if (isTyping) View.VISIBLE else View.GONE

        statusBadge.text = when {
            isTyping -> "Mengetik…"
            isNotifActive -> "Notifikasi Aktif"
            isSessionActive -> "Sesi Aktif"
            else -> "Siap"
        }

        val currentUrl = ChatSessionRepository.getBackendUrl(this)
        toggleUrlSettingsButton.text = if (ChatSessionRepository.isPlaceholderBackendUrl(currentUrl)) {
            "Atur URL Backend (Belum Diisi)"
        } else {
            getString(R.string.btn_settings_url)
        }
    }
}
