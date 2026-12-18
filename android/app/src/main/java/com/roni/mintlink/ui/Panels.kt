package com.roni.mintlink.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.roni.mintlink.data.AppLanguage
import com.roni.mintlink.data.ThemeMode
import com.roni.mintlink.data.TouchMode
import com.roni.mintlink.voice.VoiceCommands

@Composable
private fun Modifier.panelScroll(): Modifier = this
    .fillMaxWidth()
    .heightIn(max = 560.dp)
    .verticalScroll(rememberScrollState())

@Composable
private fun PanelHeader(title: String) {
    Text(title, style = MaterialTheme.typography.headlineSmall)
    Spacer(Modifier.height(12.dp))
}

// ---- Keyboard ---------------------------------------------------------------

@Composable
fun KeyboardPanel(controller: AppController) {
    val strings = controller.strings
    var text by remember { mutableStateOf("") }
    var latched by remember { mutableStateOf<Set<String>>(emptySet()) }

    fun toggleModifier(name: String) {
        latched = if (name in latched) latched - name else latched + name
    }

    fun pressKey(key: String) {
        val combo = (latched.toList() + key).joinToString("+")
        controller.sendKey(combo)
        latched = emptySet()
    }

    Column(modifier = Modifier.panelScroll()) {
        PanelHeader(strings.keyboard)
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(strings.typeHere) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            minLines = 2,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton(
                text = strings.typeOnLaptop,
                modifier = Modifier.weight(1.4f),
                enabled = text.isNotEmpty(),
            ) {
                controller.sendText(text)
                text = ""
            }
            SoftButton(text = "Enter ⏎", modifier = Modifier.weight(1f)) {
                pressKey("Return")
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            strings.specialKeys,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(10.dp))

        val modifiers = listOf("ctrl" to "Ctrl", "alt" to "Alt", "shift" to "Shift", "super" to "Super")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            modifiers.forEach { (key, label) ->
                PanelButton(
                    label = label,
                    modifier = Modifier.weight(1f),
                    selected = key in latched,
                ) { toggleModifier(key) }
            }
        }
        Spacer(Modifier.height(8.dp))
        val row1 = listOf(
            "Esc" to "Escape", "Tab" to "Tab", "⌫" to "BackSpace",
            "Del" to "Delete", "Home" to "Home", "End" to "End",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row1.forEach { (label, key) ->
                PanelButton(label, Modifier.weight(1f)) { pressKey(key) }
            }
        }
        Spacer(Modifier.height(8.dp))
        val row2 = listOf(
            "←" to "Left", "↑" to "Up", "↓" to "Down", "→" to "Right",
            "PgUp" to "Prior", "PgDn" to "Next",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row2.forEach { (label, key) ->
                PanelButton(label, Modifier.weight(1f)) { pressKey(key) }
            }
        }
        Spacer(Modifier.height(8.dp))
        for (chunk in (1..12).chunked(6)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                chunk.forEach { number ->
                    PanelButton("F$number", Modifier.weight(1f)) { pressKey("F$number") }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        Spacer(Modifier.height(8.dp))
        Text(
            strings.shortcuts,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(10.dp))
        val shortcuts = listOf(
            "Ctrl+C" to "ctrl+c", "Ctrl+V" to "ctrl+v", "Ctrl+X" to "ctrl+x",
            "Ctrl+Z" to "ctrl+z", "Ctrl+A" to "ctrl+a", "Ctrl+S" to "ctrl+s",
            "Alt+Tab" to "alt+Tab", "Ctrl+Tab" to "ctrl+Tab",
            "Ctrl+Shift+T" to "ctrl+shift+t",
        )
        shortcuts.chunked(3).forEach { chunk ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                chunk.forEach { (label, combo) ->
                    PanelButton(label, Modifier.weight(1f)) { controller.sendKey(combo) }
                }
                repeat(3 - chunk.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

// ---- Actions ------------------------------------------------------------------

@Composable
fun ActionsPanel(controller: AppController, onConfirmNeeded: (String) -> Unit) {
    val strings = controller.strings
    Column(modifier = Modifier.panelScroll()) {
        PanelHeader(strings.actions)
        val openActions = listOf(
            Triple(MintIcons.Terminal, strings.terminal, "terminal"),
            Triple(MintIcons.Globe, strings.browser, "browser"),
            Triple(MintIcons.Folder, strings.fileManager, "files"),
            Triple(MintIcons.Camera, strings.screenshot, "screenshot"),
        )
        openActions.chunked(2).forEach { chunk ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                chunk.forEach { (icon, label, action) ->
                    PanelButton(label, Modifier.weight(1f), icon = icon) {
                        controller.runAction(action)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        val systemActions = listOf(
            Triple(MintIcons.Volume, strings.volumeUp, "volume_up"),
            Triple(MintIcons.Volume, strings.volumeDown, "volume_down"),
            Triple(MintIcons.Volume, strings.mute, "mute"),
            Triple(MintIcons.Brightness, strings.brightnessUp, "brightness_up"),
            Triple(MintIcons.Brightness, strings.brightnessDown, "brightness_down"),
            Triple(MintIcons.Play, strings.playPause, "media_play"),
            Triple(MintIcons.Next, strings.nextTrack, "media_next"),
            Triple(MintIcons.Previous, strings.previousTrack, "media_prev"),
            Triple(MintIcons.Lock, strings.lock, "lock"),
        )
        systemActions.chunked(3).forEach { chunk ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                chunk.forEach { (icon, label, action) ->
                    PanelButton(label, Modifier.weight(1f), icon = icon) {
                        controller.runAction(action)
                    }
                }
                repeat(3 - chunk.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(10.dp))
        }

        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PanelButton(strings.sleep, Modifier.weight(1f), icon = MintIcons.Moon, danger = true) {
                onConfirmNeeded("sleep")
            }
            PanelButton(
                strings.restart, Modifier.weight(1f), icon = MintIcons.Restart, danger = true,
            ) { onConfirmNeeded("restart") }
            PanelButton(
                strings.shutdown, Modifier.weight(1f), icon = MintIcons.Power, danger = true,
            ) { onConfirmNeeded("shutdown") }
        }
    }
}

// ---- Clipboard ------------------------------------------------------------------

@Composable
fun ClipboardPanel(controller: AppController) {
    val strings = controller.strings
    Column(modifier = Modifier.panelScroll()) {
        PanelHeader(strings.clipboard)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PanelButton(strings.sendToLaptop, Modifier.weight(1f), icon = MintIcons.Upload) {
                controller.sendClipboardToLaptop()
            }
            PanelButton(strings.getFromLaptop, Modifier.weight(1f), icon = MintIcons.Download) {
                controller.getClipboardFromLaptop()
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                strings.clipboardAutoSync,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = controller.clipboardAutoSync,
                onCheckedChange = { controller.updateClipboardAutoSync(it) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                ),
            )
        }
    }
}

// ---- Files ------------------------------------------------------------------------

@Composable
fun FilesPanel(controller: AppController) {
    val strings = controller.strings
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) controller.sendFile(uri)
    }

    Column(modifier = Modifier.panelScroll()) {
        PanelHeader(strings.files)
        PrimaryButton(text = strings.sendFile, modifier = Modifier.fillMaxWidth()) {
            picker.launch(arrayOf("*/*"))
        }
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                strings.laptopFiles,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            SoftButton(text = strings.refresh) { controller.refreshSharedFiles() }
        }
        Spacer(Modifier.height(10.dp))
        if (controller.sharedFilesLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 2.5.dp,
            )
        } else if (controller.sharedFiles.isEmpty()) {
            Text(
                strings.noSharedFiles,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            controller.sharedFiles.forEach { file ->
                MintCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            MintIcons.Folder, contentDescription = null,
                            modifier = Modifier.size(22.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(file.name, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                formatSize(file.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        SoftButton(text = strings.getFromLaptop) {
                            controller.downloadFile(file.name)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
}

// ---- Voice --------------------------------------------------------------------------

@Composable
fun VoicePanel(controller: AppController, onConfirmNeeded: (String) -> Unit) {
    val strings = controller.strings
    val context = LocalContext.current
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { recognizer?.destroy() }
            controller.voiceListening = false
        }
    }

    fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            controller.notice = strings.voiceUnavailable
            return
        }
        runCatching { recognizer?.destroy() }
        val speech = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = speech
        speech.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                controller.voiceListening = true
            }

            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() {
                controller.voiceListening = false
            }

            override fun onError(error: Int) {
                controller.voiceListening = false
                if (error != SpeechRecognizer.ERROR_NO_MATCH &&
                    error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                ) {
                    controller.notice = strings.voiceUnknown
                }
            }

            override fun onResults(results: Bundle?) {
                controller.voiceListening = false
                val heard = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                if (!heard.isNullOrBlank()) {
                    controller.handleVoiceResult(heard)?.let(onConfirmNeeded)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "bn-BD")
            putExtra(
                RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE,
                arrayListOf("bn-BD", "en-US"),
            )
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }
        runCatching { speech.startListening(intent) }
            .onFailure { controller.notice = strings.voiceUnavailable }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) startListening() else controller.notice = strings.micPermissionNeeded
    }

    Column(
        modifier = Modifier.panelScroll(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PanelHeader(strings.voice)
        Text(
            if (controller.voiceListening) strings.speakNow else strings.voiceExamples,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        SurfaceMicButton(listening = controller.voiceListening) {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                startListening()
            } else {
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
        controller.voiceHeard?.let { heard ->
            Spacer(Modifier.height(14.dp))
            Text(
                "${strings.heard}: “$heard”",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(18.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            VoiceCommands.examples.forEach { example ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        MintIcons.Check, contentDescription = null,
                        modifier = Modifier.size(17.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("“$example”", style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
private fun SurfaceMicButton(listening: Boolean, onClick: () -> Unit) {
    androidx.compose.material3.Surface(
        shape = androidx.compose.foundation.shape.CircleShape,
        color = if (listening) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.primary
        },
        modifier = Modifier
            .size(88.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .clickable { onClick() },
    ) {
        androidx.compose.foundation.layout.Box(
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                MintIcons.Mic,
                contentDescription = null,
                modifier = Modifier.size(40.dp),
                tint = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}

// ---- Settings -------------------------------------------------------------------------

@Composable
fun SettingsPanel(controller: AppController) {
    val strings = controller.strings
    Column(modifier = Modifier.panelScroll()) {
        PanelHeader(strings.settings)

        Text(strings.language, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftButton(
                text = "English",
                modifier = Modifier.weight(1f),
                selected = controller.language == AppLanguage.ENGLISH,
            ) { controller.updateLanguage(AppLanguage.ENGLISH) }
            SoftButton(
                text = "বাংলা",
                modifier = Modifier.weight(1f),
                selected = controller.language == AppLanguage.BANGLA,
            ) { controller.updateLanguage(AppLanguage.BANGLA) }
        }
        Spacer(Modifier.height(18.dp))

        Text(strings.theme, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftButton(
                text = strings.themeSystem,
                modifier = Modifier.weight(1f),
                selected = controller.themeMode == ThemeMode.SYSTEM,
            ) { controller.updateThemeMode(ThemeMode.SYSTEM) }
            SoftButton(
                text = strings.themeLight,
                modifier = Modifier.weight(1f),
                selected = controller.themeMode == ThemeMode.LIGHT,
            ) { controller.updateThemeMode(ThemeMode.LIGHT) }
            SoftButton(
                text = strings.themeDark,
                modifier = Modifier.weight(1f),
                selected = controller.themeMode == ThemeMode.DARK,
            ) { controller.updateThemeMode(ThemeMode.DARK) }
        }
        Spacer(Modifier.height(18.dp))

        Text(strings.pictureQuality, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftButton(
                text = strings.qualitySmooth,
                modifier = Modifier.weight(1f),
                selected = controller.qualityPreset == 0,
            ) { controller.updateQualityPreset(0) }
            SoftButton(
                text = strings.qualityBalanced,
                modifier = Modifier.weight(1f),
                selected = controller.qualityPreset == 1,
            ) { controller.updateQualityPreset(1) }
            SoftButton(
                text = strings.qualitySharp,
                modifier = Modifier.weight(1f),
                selected = controller.qualityPreset == 2,
            ) { controller.updateQualityPreset(2) }
        }
        Spacer(Modifier.height(18.dp))

        Text(strings.defaultTouchMode, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftButton(
                text = strings.directTouch,
                modifier = Modifier.weight(1f),
                selected = controller.touchMode == TouchMode.DIRECT,
            ) { controller.updateTouchMode(TouchMode.DIRECT) }
            SoftButton(
                text = strings.trackpad,
                modifier = Modifier.weight(1f),
                selected = controller.touchMode == TouchMode.TRACKPAD,
            ) { controller.updateTouchMode(TouchMode.TRACKPAD) }
        }
        Spacer(Modifier.height(18.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                strings.clipboardAutoSync,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = controller.clipboardAutoSync,
                onCheckedChange = { controller.updateClipboardAutoSync(it) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                ),
            )
        }

        controller.pairedLaptop?.let { paired ->
            Spacer(Modifier.height(18.dp))
            Text(strings.pairedLaptop, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            MintCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(paired.name, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                paired.ip,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        FingerprintChip(paired.fingerprint)
                    }
                    SoftButton(text = strings.forgetPairing, modifier = Modifier.fillMaxWidth()) {
                        controller.forgetPairing()
                    }
                }
            }
        }

        FooterNote(strings)
    }
}

// ---- Guide -------------------------------------------------------------------------------

@Composable
fun GuidePanel(controller: AppController) {
    val bangla = controller.language == AppLanguage.BANGLA
    Column(modifier = Modifier.panelScroll()) {
        PanelHeader(controller.strings.guide)
        val sections: List<Pair<String, String>> = if (bangla) {
            listOf(
                "১. ল্যাপটপে receiver বসাও" to
                    "Linux Mint ল্যাপটপে MintLink receiver বসিয়ে Mint মেনু থেকে খোলো। জানালায় ৬ সংখ্যার code আর fingerprint দেখা যাবে।",
                "২. একই Wi-Fi" to
                    "ফোন আর ল্যাপটপ একই Wi-Fi-তে রাখো। মোবাইল ডেটা বা guest network-এ চলবে না।",
                "৩. জোড়া লাগাও" to
                    "এই অ্যাপে তোমার ল্যাপটপ দেখা যাবে। ট্যাপ করে fingerprint দুই স্ক্রিনে মিলিয়ে দেখো, তারপর ৬ সংখ্যার code দাও। Fingerprint না মিললে code দিও না।",
                "৪. স্ক্রিন চালাও" to
                    "ট্যাপ করলে ক্লিক, চেপে ধরলে right-click, টেনে নিলে drag। দুই আঙুলে ছবি বড় করা যায়, দুই আঙুল টানলে scroll হয়। Trackpad ধরনেও চালাতে পারো।",
                "৫. কিবোর্ড" to
                    "কিবোর্ড প্যানেলে বাংলা/English লিখে \"ল্যাপটপে লেখো\" চাপো। Esc, Ctrl, Alt, তীর চিহ্নসহ সব বিশেষ বাটনও আছে — ল্যাপটপের নষ্ট বাটনের বদলে এগুলো ব্যবহার করো।",
                "৬. ভয়েস" to
                    "মাইক্রোফোন বাটন চেপে বাংলায় বলো: \"টার্মিনাল খোলো\", \"স্ক্রিনশট নাও\", \"ভলিউম বাড়াও\"। \"লেখো …\" বললে সেই লেখা ল্যাপটপে উঠবে। টাকা/OTP/password-এর কাজ ভয়েসে হবে না।",
                "৭. ফাইল আর ক্লিপবোর্ড" to
                    "ফাইল প্যানেল থেকে ফোনের ফাইল ল্যাপটপে পাঠাও, ল্যাপটপের ফাইল ফোনে আনো। ক্লিপবোর্ড প্যানেলে copy করা লেখা দুই দিকেই পাঠানো যায়।",
                "৮. নিরাপত্তা" to
                    "Code কাউকে বলবে না। কাজ শেষে Disconnect করো। ফোন হারালে ল্যাপটপের receiver থেকে সব জোড়া বাতিল করে দাও। Router থেকে port খুলবে না — এটা শুধু বাসার Wi-Fi-এর জন্য।",
            )
        } else {
            listOf(
                "1. Install the receiver on the laptop" to
                    "Install the MintLink receiver on the Linux Mint laptop and open it from the Mint menu. Its window shows a 6-digit code and a fingerprint.",
                "2. Same Wi-Fi" to
                    "Keep phone and laptop on the same Wi-Fi. Mobile data and guest networks will not work.",
                "3. Pair once" to
                    "Your laptop appears in this app. Tap it, check the fingerprint matches on both screens, then type the 6-digit code. If the fingerprint does not match, do not enter the code.",
                "4. Control the screen" to
                    "Tap to click, long-press for right-click, drag to move things. Pinch with two fingers to zoom; slide two fingers to scroll. Trackpad mode works too.",
                "5. Keyboard" to
                    "In the Keyboard panel, type Bangla or English and tap \"Type on laptop\". Esc, Ctrl, Alt, arrows and every special key are there — use them instead of the broken laptop keys.",
                "6. Voice" to
                    "Tap the microphone and speak in Bangla: \"টার্মিনাল খোলো\", \"স্ক্রিনশট নাও\", \"ভলিউম বাড়াও\". Say \"লেখো …\" to type dictated text. Money, OTP and password work is never done by voice.",
                "7. Files and clipboard" to
                    "Send files from the phone to the laptop and bring files back in the Files panel. Copied text moves both ways in the Clipboard panel.",
                "8. Safety" to
                    "Never share the pairing code. Disconnect when you finish. If the phone is lost, revoke all pairings from the receiver window on the laptop. Never forward the ports from your router — this is for home Wi-Fi only.",
            )
        }
        sections.forEach { (title, body) ->
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(4.dp))
            Text(body, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(16.dp))
        }
        FooterNote(controller.strings)
    }
}
