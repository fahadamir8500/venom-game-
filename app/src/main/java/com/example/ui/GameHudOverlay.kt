package com.example.ui

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.ArenaHudSnapshot
import com.example.engine.Math3D
import com.example.model.GameMode
import com.example.render.ArenaGLRenderer
import com.example.render.ArenaGLView
import kotlin.math.hypot

@Composable
fun GameplayScreen(
    renderer: ArenaGLRenderer,
    hud: ArenaHudSnapshot,
    mode: GameMode,
    isPaused: Boolean,
    floatingJoystick: Boolean,
    hapticsEnabled: Boolean = true,
    onSteerAngle: (Float?) -> Unit,
    onBoostHeld: (Boolean) -> Unit,
    onTogglePause: () -> Unit,
    onRestart: () -> Unit,
    onExitToMenu: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    BackHandler {
        if (hud.matchResult != null) onExitToMenu() else onTogglePause()
    }

    // Keyboard WASD / Arrow / Space / Escape state
    val pressedKeys = remember { mutableSetOf<Int>() }
    fun updateKeyboardSteer() {
        var kx = 0f
        var kz = 0f
        if (AndroidKeyEvent.KEYCODE_W in pressedKeys || AndroidKeyEvent.KEYCODE_DPAD_UP in pressedKeys) kz -= 1f
        if (AndroidKeyEvent.KEYCODE_S in pressedKeys || AndroidKeyEvent.KEYCODE_DPAD_DOWN in pressedKeys) kz += 1f
        if (AndroidKeyEvent.KEYCODE_A in pressedKeys || AndroidKeyEvent.KEYCODE_DPAD_LEFT in pressedKeys) kx -= 1f
        if (AndroidKeyEvent.KEYCODE_D in pressedKeys || AndroidKeyEvent.KEYCODE_DPAD_RIGHT in pressedKeys) kx += 1f
        if (kx != 0f || kz != 0f) {
            onSteerAngle(Math3D.directionToAngle(kx, kz))
        }
    }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    // Clear boost when match ends or pauses
    LaunchedEffect(isPaused, hud.matchResult) {
        if (isPaused || hud.matchResult != null) {
            onBoostHeld(false)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                val code = keyEvent.nativeKeyEvent.keyCode
                when (keyEvent.type) {
                    KeyEventType.KeyDown -> {
                        if (code == AndroidKeyEvent.KEYCODE_ESCAPE || code == AndroidKeyEvent.KEYCODE_BUTTON_START) {
                            onTogglePause()
                            return@onPreviewKeyEvent true
                        }
                        if (code == AndroidKeyEvent.KEYCODE_SPACE || code == AndroidKeyEvent.KEYCODE_BUTTON_A) {
                            onBoostHeld(true)
                            return@onPreviewKeyEvent true
                        }
                        pressedKeys.add(code)
                        updateKeyboardSteer()
                    }
                    KeyEventType.KeyUp -> {
                        if (code == AndroidKeyEvent.KEYCODE_SPACE || code == AndroidKeyEvent.KEYCODE_BUTTON_A) {
                            onBoostHeld(false)
                            return@onPreviewKeyEvent true
                        }
                        pressedKeys.remove(code)
                        updateKeyboardSteer()
                    }
                }
                false
            },
    ) {
        // 3D Game World
        ArenaGLView(renderer = renderer, modifier = Modifier.fillMaxSize())

        // Danger border vignette when close to wall
        if (hud.nearWallDanger && hud.matchResult == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x28FF2E54))
            )
        }

        // HUD Overlay
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(12.dp),
        ) {
            // Top-Left: Live Leaderboard
            Surface(
                modifier = Modifier.align(Alignment.TopStart).widthIn(max = 178.dp),
                color = Color(0x990A101D),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "LEADERBOARD (${hud.playerRank}/${hud.totalSnakes})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    hud.leaderboard.forEachIndexed { idx, entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "${idx + 1}. ${entry.name.take(11)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (entry.isPlayer) FontWeight.Bold else FontWeight.Normal,
                                color = if (entry.isPlayer) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${entry.score}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (entry.isPlayer) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Top-Center: Score, Length, Coins & Timer
            Surface(
                modifier = Modifier.align(Alignment.TopCenter),
                color = Color(0xAA0A101D),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    HudMetric("SCORE", "${hud.score}", MaterialTheme.colorScheme.primary)
                    HudMetric("LEN", "${hud.length}", MaterialTheme.colorScheme.secondary)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.MonetizationOn, contentDescription = "Coins", tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("${hud.coinsCollected}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
                    }
                    val rem = hud.remainingSeconds
                    if (rem != null) {
                        val m = rem / 60
                        val s = rem % 60
                        HudMetric("TIME", String.format("%d:%02d", m, s), if (rem <= 15) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }

            // Top-Right: Minimap & Pause
            Row(
                modifier = Modifier.align(Alignment.TopEnd),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Circular Arena Radar Minimap
                Surface(
                    shape = CircleShape,
                    color = Color(0xAA0A101D),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)),
                ) {
                    Canvas(modifier = Modifier.size(72.dp).padding(6.dp)) {
                        val r = size.minDimension / 2f
                        val c = Offset(size.width / 2f, size.height / 2f)
                        drawCircle(color = Color(0x3300D4FF), radius = r, center = c, style = Stroke(width = 1.5f))
                        for (dot in hud.minimapDots) {
                            val px = c.x + dot.normX * (r - 3f)
                            val pz = c.y + dot.normZ * (r - 3f)
                            drawCircle(
                                color = Color(dot.colorArgb),
                                radius = if (dot.isPlayer) 4.5f else if (dot.isRareFood) 3f else 2.5f,
                                center = Offset(px, pz),
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onTogglePause,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xAA0A101D))
                        .testTag("pause_button"),
                ) {
                    Icon(Icons.Filled.Pause, contentDescription = "Pause", tint = MaterialTheme.colorScheme.onSurface)
                }
            }

            // Controls Layer (when alive & unpaused)
            if (!isPaused && hud.matchResult == null) {
                // Left Virtual Joystick Zone
                VirtualJoystick(
                    floating = floatingJoystick,
                    onDirectionAngle = onSteerAngle,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(0.45f)
                        .fillMaxHeight(0.46f)
                        .testTag("virtual_joystick"),
                )

                // Right Tactile Boost Button
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 18.dp),
                ) {
                    BoostPadButton(
                        isBoosting = hud.isBoosting,
                        energyFraction = hud.boostFraction,
                        onBoostHeld = { held ->
                            if (held && hapticsEnabled) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            onBoostHeld(held)
                        },
                    )
                }
            }
        }

        // Pause Overlay
        if (isPaused && hud.matchResult == null) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xCC070B14)),
                contentAlignment = Alignment.Center,
            ) {
                Card(
                    modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth().padding(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("GAME PAUSED", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                        Text(mode.title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = onTogglePause,
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("resume_button"),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("RESUME", style = MaterialTheme.typography.labelLarge)
                        }
                        if (!mode.isMultiplayer) {
                            OutlinedButton(
                                onClick = onRestart,
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pause_restart_button"),
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("RESTART", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        OutlinedButton(
                            onClick = onExitToMenu,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pause_menu_button"),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            Icon(Icons.Filled.Home, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("MAIN MENU", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        // Game Over / Victory Summary Modal
        val result = hud.matchResult
        if (result != null) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xD8070B14)),
                contentAlignment = Alignment.Center,
            ) {
                Card(
                    modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth().padding(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        2.dp,
                        if (result.victory) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.EmojiEvents,
                            contentDescription = null,
                            tint = if (result.victory) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(46.dp),
                        )
                        Text(
                            text = if (result.victory) "ARENA VICTORY!" else "MATCH OVER",
                            style = MaterialTheme.typography.headlineMedium,
                            color = if (result.victory) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                        )
                        Text(
                            text = result.reason,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SummaryStat("SCORE", "${result.finalScore}", Modifier.weight(1f))
                            SummaryStat("RANK", "#${result.finalRank}/${result.totalContenders}", Modifier.weight(1f))
                            SummaryStat("MAX LEN", "${result.maxLength}", Modifier.weight(1f))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SummaryStat("TIME", "${result.survivalSeconds}s", Modifier.weight(1f))
                            SummaryStat("KILLS", "${result.kills}", Modifier.weight(1f))
                            SummaryStat("COINS", "+${result.coinsEarned}", Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = onRestart,
                            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("play_again_button"),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (mode.isMultiplayer) "BACK TO LOBBY" else "PLAY AGAIN", style = MaterialTheme.typography.labelLarge)
                        }
                        OutlinedButton(
                            onClick = onExitToMenu,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("game_over_menu_button"),
                        ) {
                            Icon(Icons.Filled.Home, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("MAIN MENU", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HudMetric(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

@Composable
private fun SummaryStat(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small,
    ) {
        Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun VirtualJoystick(
    floating: Boolean,
    onDirectionAngle: (Float?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var centerOffset by remember { mutableStateOf<Offset?>(null) }
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    val maxRadius = 115f

    Box(
        modifier = modifier
            .pointerInput(floating) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val fixedCenter = Offset(size.width * 0.34f, size.height * 0.66f)
                    val center = if (floating) down.position else fixedCenter
                    centerOffset = center
                    val startDelta = down.position - center
                    val startDist = hypot(startDelta.x, startDelta.y)
                    knobOffset = if (startDist > maxRadius) {
                        Offset(startDelta.x / startDist * maxRadius, startDelta.y / startDist * maxRadius)
                    } else {
                        startDelta
                    }
                    if (!floating && startDist > 8f) {
                        onDirectionAngle(Math3D.directionToAngle(startDelta.x, startDelta.y))
                    }
                    down.consume()

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        val raw = change.position - center
                        val dist = hypot(raw.x, raw.y)
                        knobOffset = if (dist > maxRadius) {
                            Offset(raw.x / dist * maxRadius, raw.y / dist * maxRadius)
                        } else {
                            raw
                        }
                        if (dist > 8f) {
                            onDirectionAngle(Math3D.directionToAngle(raw.x, raw.y))
                        }
                        change.consume()
                    }
                    centerOffset = null
                    knobOffset = Offset.Zero
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val baseCenter = centerOffset ?: Offset(size.width * 0.34f, size.height * 0.66f)
            drawCircle(
                color = Color(0x3300E5A3),
                radius = maxRadius,
                center = baseCenter,
            )
            drawCircle(
                color = Color(0x9900E5A3),
                radius = maxRadius,
                center = baseCenter,
                style = Stroke(width = 3f),
            )
            val knobCenter = baseCenter + knobOffset
            if (knobOffset != Offset.Zero) {
                drawLine(
                    color = Color(0x8800E5A3),
                    start = baseCenter,
                    end = knobCenter,
                    strokeWidth = 6f,
                )
            }
            drawCircle(
                color = Color(0xCC00E5A3),
                radius = 44f,
                center = knobCenter,
            )
        }
    }
}

@Composable
private fun BoostPadButton(
    isBoosting: Boolean,
    energyFraction: Float,
    onBoostHeld: (Boolean) -> Unit,
) {
    val activeColor = if (isBoosting) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
    Box(
        modifier = Modifier
            .size(96.dp)
            .clip(CircleShape)
            .background(if (isBoosting) Color(0xCCFFC845) else Color(0x880F1626))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        onBoostHeld(true)
                        tryAwaitRelease()
                        onBoostHeld(false)
                    }
                )
            }
            .testTag("boost_button"),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                color = activeColor.copy(alpha = 0.3f),
                style = Stroke(width = 6f),
            )
            drawArc(
                color = activeColor,
                startAngle = -90f,
                sweepAngle = 360f * energyFraction,
                useCenter = false,
                style = Stroke(width = 7f),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Filled.Bolt,
                contentDescription = "Boost",
                tint = if (isBoosting) Color(0xFF070B14) else activeColor,
                modifier = Modifier.size(32.dp),
            )
            Text(
                text = "BOOST",
                style = MaterialTheme.typography.labelSmall,
                color = if (isBoosting) Color(0xFF070B14) else Color.White,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
