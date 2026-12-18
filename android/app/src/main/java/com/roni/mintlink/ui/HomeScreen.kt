package com.roni.mintlink.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.roni.mintlink.data.AppLanguage
import com.roni.mintlink.net.ConnectionState

@Composable
fun HomeScreen(
    controller: AppController,
    onOpenSettings: () -> Unit,
    onOpenGuide: () -> Unit,
) {
    val strings = controller.strings
    val state by controller.connectionState.collectAsState()
    var manualIpDialog by remember { mutableStateOf(false) }
    var forgetDialog by remember { mutableStateOf(false) }
    var pairingIp by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { controller.search() }
    LaunchedEffect(state) {
        if (state !is ConnectionState.AwaitingPairing) code = ""
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Soft sage corner shapes, like the design previews.
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(190.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        MintIcons.Phone, contentDescription = null,
                        modifier = Modifier.size(30.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Icon(
                        MintIcons.Wifi, contentDescription = null,
                        modifier = Modifier.size(26.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Icon(
                        MintIcons.Laptop, contentDescription = null,
                        modifier = Modifier.size(34.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LanguageSwitch(controller)
                    IconCircleButton(MintIcons.Guide, strings.guide, onOpenGuide)
                    IconCircleButton(MintIcons.Settings, strings.settings, onOpenSettings)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("MintLink Remote", style = MaterialTheme.typography.displaySmall)
                Text(
                    strings.tagline,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    strings.taglineSecond,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            val awaiting = state as? ConnectionState.AwaitingPairing
            if (awaiting != null) {
                PairingCard(
                    controller = controller,
                    laptopName = awaiting.hello.name,
                    fingerprint = awaiting.hello.fingerprint,
                    warnings = awaiting.hello.warnings,
                    code = code,
                    onCodeChange = { code = it.filter { ch -> ch.isDigit() }.take(6) },
                    onConnect = { controller.submitPairingCode(code, pairingIp) },
                )
            } else {
                controller.pairedLaptop?.let { paired ->
                    MintCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            pairingIp = paired.ip
                            controller.connectTo(paired.ip)
                        },
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LaptopBadge()
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(paired.name, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${paired.ip} · Linux Mint",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                FingerprintChip(paired.fingerprint)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StatusDot(active = true)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    strings.tapToConnect,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            TextButton(onClick = { forgetDialog = true }) {
                                Text(strings.forgetPairing, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }

                if (controller.searching) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 2.5.dp,
                        )
                        Text(strings.searching, style = MaterialTheme.typography.bodyLarge)
                    }
                }

                controller.discovered
                    .filter { it.ip != controller.pairedLaptop?.ip }
                    .forEach { laptop ->
                        MintCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                pairingIp = laptop.ip
                                controller.connectTo(laptop.ip)
                            },
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    LaptopBadge()
                                    Spacer(Modifier.width(14.dp))
                                    Column {
                                        Text(laptop.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "${laptop.ip} · Linux Mint",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StatusDot(active = true)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        strings.foundNearby,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }

                if (!controller.searching && controller.discovered.isEmpty() &&
                    controller.pairedLaptop == null
                ) {
                    MintCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(strings.noLaptopFound, style = MaterialTheme.typography.titleMedium)
                            Text(
                                strings.noLaptopHint,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SoftButton(
                        text = strings.searchAgain,
                        modifier = Modifier.weight(1f),
                        enabled = !controller.searching,
                    ) { controller.search() }
                    SoftButton(
                        text = strings.enterIpManually,
                        modifier = Modifier.weight(1.4f),
                    ) { manualIpDialog = true }
                }
            }

            if (controller.busy || state is ConnectionState.Connecting) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 2.5.dp,
                    )
                    Text(strings.connecting, style = MaterialTheme.typography.bodyLarge)
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        MintIcons.Shield, contentDescription = null,
                        modifier = Modifier.size(26.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(strings.sameWifiNote, style = MaterialTheme.typography.bodyLarge)
                }
            }

            FooterNote(strings)
        }
    }

    if (manualIpDialog) {
        var ipText by remember { mutableStateOf(controller.pairedLaptop?.ip ?: "192.168.") }
        AlertDialog(
            onDismissRequest = { manualIpDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(strings.enterIpManually, style = MaterialTheme.typography.headlineSmall) },
            text = {
                OutlinedTextField(
                    value = ipText,
                    onValueChange = { ipText = it.trim() },
                    label = { Text(strings.ipAddress) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                )
            },
            confirmButton = {
                PrimaryButton(
                    text = strings.connect,
                    enabled = ipText.isNotBlank(),
                ) {
                    manualIpDialog = false
                    pairingIp = ipText
                    controller.connectTo(ipText)
                }
            },
            dismissButton = {
                TextButton(onClick = { manualIpDialog = false }) {
                    Text(strings.cancel, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        )
    }

    if (forgetDialog) {
        ConfirmDialog(
            title = strings.forgetPairingTitle,
            body = strings.forgetPairingBody,
            confirmText = strings.forget,
            cancelText = strings.cancel,
            onConfirm = {
                forgetDialog = false
                controller.forgetPairing()
            },
            onDismiss = { forgetDialog = false },
        )
    }
}

@Composable
private fun LaptopBadge() {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.size(56.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                MintIcons.Laptop, contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
fun IconCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(
            1.dp, MaterialTheme.colorScheme.outline,
        ),
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable { onClick() },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon, contentDescription = label,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
fun LanguageSwitch(controller: AppController) {
    val isBangla = controller.language == AppLanguage.BANGLA
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(
            1.dp, MaterialTheme.colorScheme.outline,
        ),
    ) {
        Row(modifier = Modifier.padding(3.dp)) {
            LanguageChip("EN", selected = !isBangla) {
                controller.updateLanguage(AppLanguage.ENGLISH)
            }
            LanguageChip("বাংলা", selected = isBangla) {
                controller.updateLanguage(AppLanguage.BANGLA)
            }
        }
    }
}

@Composable
private fun LanguageChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable { onClick() },
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
private fun PairingCard(
    controller: AppController,
    laptopName: String,
    fingerprint: String,
    warnings: List<String>,
    code: String,
    onCodeChange: (String) -> Unit,
    onConnect: () -> Unit,
) {
    val strings = controller.strings
    MintCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LaptopBadge()
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(laptopName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Linux Mint",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FingerprintChip(fingerprint)
            }
            Text(
                strings.fingerprintCheck,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                strings.fingerprintMismatchStop,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.SemiBold,
            )
            if (warnings.isNotEmpty()) {
                Text(
                    strings.waylandWarning,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(strings.pairingCode, style = MaterialTheme.typography.headlineSmall)
            Text(
                strings.pairingHint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CodeBoxes(code = code, onCodeChange = onCodeChange)
            PrimaryButton(
                text = strings.connectToLaptop,
                modifier = Modifier.fillMaxWidth(),
                enabled = code.length == 6 && !controller.busy,
                onClick = onConnect,
            )
            TextButton(onClick = { controller.disconnect() }) {
                Text(strings.cancel, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun CodeBoxes(code: String, onCodeChange: (String) -> Unit) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    Box(modifier = Modifier.fillMaxWidth()) {
        BasicTextField(
            value = code,
            onValueChange = onCodeChange,
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .focusRequester(focusRequester),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            textStyle = TextStyle(color = Color.Transparent, fontSize = 1.sp),
            cursorBrush = SolidColor(Color.Transparent),
            decorationBox = { inner ->
                Box {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        for (index in 0 until 6) {
                            val digit = code.getOrNull(index)?.toString() ?: ""
                            val active = index == code.length
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(64.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surface)
                                    .border(
                                        width = if (active || digit.isNotEmpty()) 2.dp else 1.dp,
                                        color = if (active || digit.isNotEmpty()) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outline
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    digit,
                                    style = TextStyle(
                                        fontFamily = FontFamily.Serif,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 28.sp,
                                        textAlign = TextAlign.Center,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                    Box(modifier = Modifier.size(1.dp)) { inner() }
                }
            },
        )
    }
}
