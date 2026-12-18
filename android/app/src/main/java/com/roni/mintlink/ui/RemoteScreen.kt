package com.roni.mintlink.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.roni.mintlink.data.TouchMode
import com.roni.mintlink.net.ConnectionState
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

enum class Panel { NONE, KEYBOARD, VOICE, FILES, ACTIONS, CLIPBOARD, SETTINGS, GUIDE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteScreen(controller: AppController) {
    val strings = controller.strings
    val state by controller.connectionState.collectAsState()
    val frame by controller.client.frame.collectAsState()
    val transfer by controller.client.transfer.collectAsState()
    val hello = (state as? ConnectionState.Connected)?.hello
    var panel by remember { mutableStateOf(Panel.NONE) }
    var confirmAction by remember { mutableStateOf<String?>(null) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var actualSize by remember { mutableStateOf(false) }
    // Last known laptop pointer position (normalized), for mouse-bar clicks.
    var pointerPos by remember { mutableStateOf(Offset(0.5f, 0.5f)) }

    val landscape = LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                hello?.name ?: "Linux Mint",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.width(12.dp))
            StatusDot(active = true)
            Spacer(Modifier.width(6.dp))
            Text(
                strings.connected,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            SoftButton(text = strings.disconnect) { controller.disconnect() }
        }

        if (hello != null && hello.warnings.isNotEmpty()) {
            Text(
                strings.waylandWarning,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        // Live laptop screen.
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            val containerW = constraints.maxWidth.toFloat()
            val containerH = constraints.maxHeight.toFloat()
            val bitmap = frame
            if (bitmap == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        strings.connecting,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                val baseScale = if (actualSize) {
                    1f
                } else {
                    minOf(containerW / bitmap.width, containerH / bitmap.height)
                }
                val imageW = bitmap.width * baseScale * zoom
                val imageH = bitmap.height * baseScale * zoom
                val originX = (containerW - imageW) / 2f + pan.x
                val originY = (containerH - imageH) / 2f + pan.y

                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier
                        .size(
                            width = with(androidx.compose.ui.platform.LocalDensity.current) {
                                imageW.toDp()
                            },
                            height = with(androidx.compose.ui.platform.LocalDensity.current) {
                                imageH.toDp()
                            },
                        )
                        .offset { IntOffset(originX.roundToInt(), originY.roundToInt()) },
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(controller.touchMode, bitmap.width, bitmap.height) {
                            handleGestures(
                                controller = controller,
                                containerW = containerW,
                                containerH = containerH,
                                imageWProvider = {
                                    val base = if (actualSize) 1f else minOf(
                                        containerW / bitmap.width,
                                        containerH / bitmap.height,
                                    )
                                    bitmap.width * base * zoom
                                },
                                imageHProvider = {
                                    val base = if (actualSize) 1f else minOf(
                                        containerW / bitmap.width,
                                        containerH / bitmap.height,
                                    )
                                    bitmap.height * base * zoom
                                },
                                panProvider = { pan },
                                onZoomPan = { newZoom, newPan ->
                                    zoom = newZoom
                                    pan = newPan
                                },
                                zoomProvider = { zoom },
                                onPointerPos = { pointerPos = it },
                                pointerPosProvider = { pointerPos },
                                screenW = hello?.screenWidth?.takeIf { it > 0 } ?: bitmap.width,
                                screenH = hello?.screenHeight?.takeIf { it > 0 } ?: bitmap.height,
                            )
                        },
                )

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                ) {
                    Text(
                        strings.pinchToZoom,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        transfer?.let { progress ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "${progress.fileName} · ${(progress.fraction * 100).roundToInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LinearProgressIndicator(
                    progress = { progress.fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }
        }

        // Mode + size controls.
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
            SoftButton(
                text = if (actualSize) strings.fitScreen else strings.actualSize,
                modifier = Modifier.weight(1f),
            ) {
                actualSize = !actualSize
                zoom = 1f
                pan = Offset.Zero
            }
        }

        // Mouse buttons + scroll.
        MintCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PanelButton(strings.left, Modifier.weight(1.2f)) {
                    controller.pointer("click", pointerPos.x.toDouble(), pointerPos.y.toDouble())
                }
                PanelButton(strings.middle, Modifier.weight(1f)) {
                    controller.pointer(
                        "middleclick", pointerPos.x.toDouble(), pointerPos.y.toDouble(),
                    )
                }
                PanelButton(strings.right, Modifier.weight(1.2f)) {
                    controller.pointer(
                        "rightclick", pointerPos.x.toDouble(), pointerPos.y.toDouble(),
                    )
                }
                PanelButton("▲", Modifier.weight(0.7f)) {
                    controller.scroll(-3, pointerPos.x.toDouble(), pointerPos.y.toDouble())
                }
                PanelButton("▼", Modifier.weight(0.7f)) {
                    controller.scroll(3, pointerPos.x.toDouble(), pointerPos.y.toDouble())
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionTile(MintIcons.Keyboard, strings.keyboard, Modifier.weight(1f)) {
                panel = Panel.KEYBOARD
            }
            ActionTile(MintIcons.Mic, strings.voice, Modifier.weight(1f)) {
                panel = Panel.VOICE
            }
            ActionTile(MintIcons.Folder, strings.files, Modifier.weight(1f)) {
                panel = Panel.FILES
                controller.refreshSharedFiles()
            }
            ActionTile(MintIcons.Actions, strings.actions, Modifier.weight(1f)) {
                panel = Panel.ACTIONS
            }
        }
        if (!landscape) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile(MintIcons.Clipboard, strings.clipboard, Modifier.weight(1f)) {
                    panel = Panel.CLIPBOARD
                }
                ActionTile(MintIcons.Guide, strings.guide, Modifier.weight(1f)) {
                    panel = Panel.GUIDE
                }
                ActionTile(MintIcons.Settings, strings.settings, Modifier.weight(1f)) {
                    panel = Panel.SETTINGS
                }
                Spacer(Modifier.weight(1f))
            }
        }
    }

    if (panel != Panel.NONE) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { panel = Panel.NONE },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.background,
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            ) {
                when (panel) {
                    Panel.KEYBOARD -> KeyboardPanel(controller)
                    Panel.VOICE -> VoicePanel(controller) { action -> confirmAction = action }
                    Panel.FILES -> FilesPanel(controller)
                    Panel.ACTIONS -> ActionsPanel(controller) { action -> confirmAction = action }
                    Panel.CLIPBOARD -> ClipboardPanel(controller)
                    Panel.SETTINGS -> SettingsPanel(controller)
                    Panel.GUIDE -> GuidePanel(controller)
                    Panel.NONE -> Unit
                }
            }
        }
    }

    confirmAction?.let { action ->
        val body = when (action) {
            "sleep" -> strings.confirmSleep
            "restart" -> strings.confirmRestart
            else -> strings.confirmShutdown
        }
        ConfirmDialog(
            title = strings.confirmTitle,
            body = body,
            confirmText = strings.yesDoIt,
            cancelText = strings.cancel,
            onConfirm = {
                controller.runAction(action, confirm = true)
                confirmAction = null
            },
            onDismiss = { confirmAction = null },
        )
    }
}

/**
 * Touch handling for the live screen.
 *
 * Direct mode: tap = click there, long-press = right-click, drag = drag.
 * Trackpad mode: slide = move pointer, tap = click, two-finger tap =
 * right-click, two-finger slide = scroll. Two fingers always pinch-zoom
 * and pan the picture itself.
 */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.handleGestures(
    controller: AppController,
    containerW: Float,
    containerH: Float,
    imageWProvider: () -> Float,
    imageHProvider: () -> Float,
    panProvider: () -> Offset,
    zoomProvider: () -> Float,
    onZoomPan: (Float, Offset) -> Unit,
    onPointerPos: (Offset) -> Unit,
    pointerPosProvider: () -> Offset,
    screenW: Int,
    screenH: Int,
) {
    fun toNormalized(pos: Offset): Offset {
        val imageW = imageWProvider()
        val imageH = imageHProvider()
        val originX = (containerW - imageW) / 2f + panProvider().x
        val originY = (containerH - imageH) / 2f + panProvider().y
        return Offset(
            ((pos.x - originX) / imageW).coerceIn(0f, 1f),
            ((pos.y - originY) / imageH).coerceIn(0f, 1f),
        )
    }

    var lastTapTime = 0L
    var lastTapPos = Offset.Zero
    awaitPointerEventScope {
        while (true) {
            val down = awaitPointerEvent()
            val firstChange = down.changes.firstOrNull { it.pressed } ?: continue
            val startTime = firstChange.uptimeMillis
            var lastPos = firstChange.position
            var startPos = firstChange.position
            var moved = false
            var dragging = false
            var longPressed = false
            var twoFinger = false
            var lastCentroid: Offset? = null
            var lastSpan = 0f
            var scrollAccumulator = 0f

            while (true) {
                val event = withTimeoutOrNull(480) { awaitPointerEvent() }
                if (event == null) {
                    // No movement for a while: long-press = right-click.
                    if (!moved && !twoFinger && !longPressed) {
                        longPressed = true
                        val target = if (controller.touchMode == TouchMode.DIRECT) {
                            toNormalized(startPos)
                        } else {
                            pointerPosProvider()
                        }
                        onPointerPos(target)
                        controller.pointer(
                            "rightclick", target.x.toDouble(), target.y.toDouble(),
                        )
                    }
                    continue
                }
                val pressed = event.changes.filter { it.pressed }
                if (pressed.isEmpty()) {
                    // All fingers up.
                    val duration = event.changes.first().uptimeMillis - startTime
                    if (dragging) {
                        val end = toNormalized(lastPos)
                        controller.pointer("up", end.x.toDouble(), end.y.toDouble())
                    } else if (!moved && !longPressed && duration < 400) {
                        if (twoFinger) {
                            val target = if (controller.touchMode == TouchMode.DIRECT) {
                                toNormalized(startPos)
                            } else {
                                pointerPosProvider()
                            }
                            onPointerPos(target)
                            controller.pointer(
                                "rightclick", target.x.toDouble(), target.y.toDouble(),
                            )
                        } else {
                            val target = if (controller.touchMode == TouchMode.DIRECT) {
                                toNormalized(startPos)
                            } else {
                                pointerPosProvider()
                            }
                            onPointerPos(target)
                            val now = event.changes.first().uptimeMillis
                            val isDouble = now - lastTapTime < 350 &&
                                hypot(
                                    (startPos.x - lastTapPos.x).toDouble(),
                                    (startPos.y - lastTapPos.y).toDouble(),
                                ) < 60
                            if (isDouble) {
                                controller.pointer(
                                    "dblclick", target.x.toDouble(), target.y.toDouble(),
                                )
                                lastTapTime = 0L
                            } else {
                                controller.pointer(
                                    "click", target.x.toDouble(), target.y.toDouble(),
                                )
                                lastTapTime = now
                                lastTapPos = startPos
                            }
                        }
                    }
                    break
                }

                if (pressed.size >= 2) {
                    if (!twoFinger) {
                        twoFinger = true
                        if (dragging) {
                            val end = toNormalized(lastPos)
                            controller.pointer("up", end.x.toDouble(), end.y.toDouble())
                            dragging = false
                        }
                        startPos = Offset(
                            (pressed[0].position.x + pressed[1].position.x) / 2f,
                            (pressed[0].position.y + pressed[1].position.y) / 2f,
                        )
                    }
                    val centroid = Offset(
                        (pressed[0].position.x + pressed[1].position.x) / 2f,
                        (pressed[0].position.y + pressed[1].position.y) / 2f,
                    )
                    val span = hypot(
                        (pressed[0].position.x - pressed[1].position.x).toDouble(),
                        (pressed[0].position.y - pressed[1].position.y).toDouble(),
                    ).toFloat()
                    val previousCentroid = lastCentroid
                    if (previousCentroid != null && lastSpan > 0f) {
                        val ratio = span / lastSpan
                        val delta = centroid - previousCentroid
                        if (abs(ratio - 1f) > 0.01f || zoomProvider() > 1.01f) {
                            val newZoom = (zoomProvider() * ratio).coerceIn(1f, 6f)
                            val newPan = if (newZoom <= 1.01f) {
                                Offset.Zero
                            } else {
                                panProvider() + delta
                            }
                            onZoomPan(newZoom, newPan)
                            if (abs(delta.x) + abs(delta.y) > 4f) moved = true
                        } else {
                            // Not zoomed: two-finger slide scrolls the laptop.
                            scrollAccumulator += delta.y
                            if (abs(scrollAccumulator) > 36f) {
                                val clicks = (scrollAccumulator / 36f).toInt()
                                val target = toNormalized(centroid)
                                controller.scroll(
                                    if (clicks > 0) -abs(clicks) else abs(clicks),
                                    target.x.toDouble(), target.y.toDouble(),
                                )
                                scrollAccumulator = 0f
                                moved = true
                            }
                        }
                    }
                    lastCentroid = centroid
                    lastSpan = span
                    continue
                }

                // Single finger.
                val change = pressed.first()
                val pos = change.position
                val delta = pos - lastPos
                if (hypot((pos.x - startPos.x).toDouble(), (pos.y - startPos.y).toDouble()) > 14) {
                    moved = true
                }
                if (moved && !longPressed) {
                    when (controller.touchMode) {
                        TouchMode.DIRECT -> {
                            val target = toNormalized(pos)
                            if (!dragging) {
                                val start = toNormalized(startPos)
                                controller.pointer(
                                    "down", start.x.toDouble(), start.y.toDouble(),
                                )
                                dragging = true
                            }
                            onPointerPos(target)
                            controller.pointer("move", target.x.toDouble(), target.y.toDouble())
                        }
                        TouchMode.TRACKPAD -> {
                            val sensitivity = 1.7f
                            val dx = (delta.x * sensitivity).roundToInt()
                            val dy = (delta.y * sensitivity).roundToInt()
                            if (dx != 0 || dy != 0) {
                                controller.pointerRel(dx, dy)
                                val current = pointerPosProvider()
                                onPointerPos(
                                    Offset(
                                        (current.x + dx.toFloat() / screenW).coerceIn(0f, 1f),
                                        (current.y + dy.toFloat() / screenH).coerceIn(0f, 1f),
                                    ),
                                )
                            }
                        }
                    }
                }
                lastPos = pos
                if (event.type == PointerEventType.Release) break
            }
        }
    }
}
