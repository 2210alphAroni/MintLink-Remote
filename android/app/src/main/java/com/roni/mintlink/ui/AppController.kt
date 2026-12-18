package com.roni.mintlink.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.roni.mintlink.data.AppLanguage
import com.roni.mintlink.data.PairedLaptop
import com.roni.mintlink.data.SettingsStore
import com.roni.mintlink.data.ThemeMode
import com.roni.mintlink.data.TouchMode
import com.roni.mintlink.net.ConnectionState
import com.roni.mintlink.net.DiscoveredLaptop
import com.roni.mintlink.net.MintLinkClient
import com.roni.mintlink.net.Protocol
import com.roni.mintlink.voice.VoiceCommands
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class SharedFile(val name: String, val size: Long)

/** Holds app state and every action the screens can trigger. */
class AppController(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    val store = SettingsStore(context)
    val client = MintLinkClient(context, scope, store.phoneName)

    var language by mutableStateOf(store.language)
        private set
    var themeMode by mutableStateOf(store.themeMode)
        private set
    var touchMode by mutableStateOf(store.touchMode)
        private set
    var qualityPreset by mutableStateOf(store.qualityPreset)
        private set
    var clipboardAutoSync by mutableStateOf(store.clipboardAutoSync)
        private set
    var pairedLaptop by mutableStateOf(store.pairedLaptop)
        private set

    var discovered by mutableStateOf<List<DiscoveredLaptop>>(emptyList())
        private set
    var searching by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var notice by mutableStateOf<String?>(null)
    var sharedFiles by mutableStateOf<List<SharedFile>>(emptyList())
        private set
    var sharedFilesLoading by mutableStateOf(false)
        private set
    var voiceHeard by mutableStateOf<String?>(null)
    var voiceListening by mutableStateOf(false)

    val strings: Strings get() = stringsFor(language)
    val connectionState get() = client.state

    init {
        scope.launch {
            client.messages.collect { message -> onMessage(message) }
        }
        scope.launch {
            client.state.collect { state ->
                if (state is ConnectionState.Connected) {
                    client.startStream(store.streamQuality, store.streamFps, store.streamScale)
                    if (store.clipboardAutoSync) {
                        phoneClipboardText()?.let { client.send(Protocol.clipboardSet(it)) }
                    }
                }
            }
        }
    }

    // ---- Settings ----------------------------------------------------------

    fun updateLanguage(value: AppLanguage) {
        language = value
        store.language = value
    }

    fun updateThemeMode(value: ThemeMode) {
        themeMode = value
        store.themeMode = value
    }

    fun updateTouchMode(value: TouchMode) {
        touchMode = value
        store.touchMode = value
    }

    fun updateQualityPreset(value: Int) {
        qualityPreset = value
        store.qualityPreset = value
        if (client.state.value is ConnectionState.Connected) {
            client.startStream(store.streamQuality, store.streamFps, store.streamScale)
        }
    }

    fun updateClipboardAutoSync(value: Boolean) {
        clipboardAutoSync = value
        store.clipboardAutoSync = value
    }

    // ---- Discovery and connection ------------------------------------------

    fun search() {
        if (searching) return
        searching = true
        scope.launch {
            discovered = client.discover()
            searching = false
        }
    }

    /** Connect to a laptop; auto-authenticates when it is the paired one. */
    fun connectTo(ip: String) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val paired = store.pairedLaptop
                val token = store.deviceToken()
                val hello = client.connect(
                    ip = ip,
                    pinnedFingerprint = if (paired != null && token != null) {
                        paired.fingerprint
                    } else {
                        null
                    },
                )
                if (paired != null && token != null &&
                    hello.fingerprint.equals(paired.fingerprint, ignoreCase = true)
                ) {
                    client.auth(token)
                    store.updateLaptopIp(ip)
                    pairedLaptop = store.pairedLaptop
                }
                // Otherwise the UI now shows fingerprint + pairing code entry.
            } catch (e: Exception) {
                notice = e.message ?: strings.connectionEnded
            } finally {
                busy = false
            }
        }
    }

    fun submitPairingCode(code: String, ip: String) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val state = client.state.value as? ConnectionState.AwaitingPairing
                    ?: throw IllegalStateException(strings.connectionEnded)
                val token = client.pair(code)
                val laptop = PairedLaptop(state.hello.name, ip, state.hello.fingerprint)
                store.savePairing(laptop, token)
                pairedLaptop = laptop
            } catch (e: Exception) {
                notice = e.message ?: strings.wrongCode
            } finally {
                busy = false
            }
        }
    }

    fun disconnect() = client.disconnect()

    fun forgetPairing() {
        client.disconnect()
        store.forgetPairing()
        pairedLaptop = null
    }

    // ---- Remote control ------------------------------------------------------

    fun pointer(action: String, x: Double, y: Double) =
        client.send(Protocol.pointer(action, x, y))

    fun pointerRel(dx: Int, dy: Int) = client.send(Protocol.pointerRel(dx, dy))

    fun scroll(dy: Int, x: Double? = null, y: Double? = null) =
        client.send(Protocol.scroll(dy, x, y))

    fun sendKey(combo: String) = client.send(Protocol.key(combo))

    fun sendText(text: String) {
        if (text.isNotEmpty()) client.send(Protocol.text(text))
    }

    fun runAction(name: String, confirm: Boolean = false) =
        client.send(Protocol.action(name, confirm))

    // ---- Clipboard -----------------------------------------------------------

    fun phoneClipboardText(): String? {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = manager?.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        return clip.getItemAt(0).coerceToText(context)?.toString()
    }

    fun sendClipboardToLaptop() {
        val text = phoneClipboardText()
        if (text.isNullOrEmpty()) {
            notice = strings.clipboardEmpty
        } else {
            client.send(Protocol.clipboardSet(text))
            notice = strings.savedOnLaptop
        }
    }

    fun getClipboardFromLaptop() = client.send(Protocol.clipboardGet())

    private fun setPhoneClipboard(text: String) {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        manager?.setPrimaryClip(ClipData.newPlainText("MintLink", text))
    }

    // ---- Files -----------------------------------------------------------------

    fun sendFile(uri: Uri) {
        scope.launch {
            try {
                var name = "file"
                var size = -1L
                withContext(Dispatchers.IO) {
                    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                            if (nameIndex >= 0) name = cursor.getString(nameIndex) ?: name
                            if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                                size = cursor.getLong(sizeIndex)
                            }
                        }
                    }
                    if (size < 0) {
                        // Unknown size: read once to measure, then stream again.
                        size = context.contentResolver.openInputStream(uri)?.use { input ->
                            var total = 0L
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                total += read
                            }
                            total
                        } ?: 0L
                    }
                }
                client.sendFile(name, size) { context.contentResolver.openInputStream(uri) }
            } catch (e: Exception) {
                notice = e.message ?: strings.connectionEnded
            }
        }
    }

    fun refreshSharedFiles() {
        sharedFilesLoading = true
        client.send(Protocol.listShared())
    }

    fun downloadFile(name: String) = client.send(Protocol.download(name))

    // ---- Voice -------------------------------------------------------------------

    /** Returns a confirmation action name when the user must confirm first. */
    fun handleVoiceResult(speech: String): String? {
        voiceHeard = speech
        return when (val result = VoiceCommands.parse(speech)) {
            is VoiceCommands.Result.RunAction -> {
                runAction(result.name)
                null
            }
            is VoiceCommands.Result.NeedsConfirmation -> result.name
            is VoiceCommands.Result.TypeText -> {
                sendText(result.text)
                null
            }
            is VoiceCommands.Result.SendKey -> {
                sendKey(result.combo)
                null
            }
            VoiceCommands.Result.Refused -> {
                notice = strings.voiceRefused
                null
            }
            VoiceCommands.Result.Unknown -> {
                notice = strings.voiceUnknown
                null
            }
        }
    }

    // ---- Incoming messages ---------------------------------------------------------

    private fun onMessage(message: JSONObject) {
        when (message.optString("t")) {
            "clipboard" -> {
                val text = message.optString("text")
                if (text.isNotEmpty()) {
                    setPhoneClipboard(text)
                    notice = strings.savedOnPhone
                }
            }
            "action_result" -> {
                val text = message.optString("message")
                if (text.isNotBlank()) notice = text
            }
            "file_saved" -> notice = strings.savedOnLaptop + ": " + message.optString("name")
            "file_error" -> notice = message.optString("message")
            "download_saved" -> notice = strings.savedOnPhone + ": " + message.optString("name")
            "shared_files" -> {
                sharedFilesLoading = false
                val files = mutableListOf<SharedFile>()
                message.optJSONArray("files")?.let { array ->
                    for (i in 0 until array.length()) {
                        val item = array.optJSONObject(i) ?: continue
                        files += SharedFile(item.optString("name"), item.optLong("size"))
                    }
                }
                sharedFiles = files
            }
            "error" -> {
                val text = message.optString("message")
                if (text.isNotBlank() &&
                    client.state.value is ConnectionState.Connected
                ) {
                    notice = text
                }
            }
        }
    }
}
