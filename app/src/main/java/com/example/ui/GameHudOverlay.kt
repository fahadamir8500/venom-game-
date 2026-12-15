package com.example.ui

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.ArenaHudSnapshot
import com.example.engine.Math3D
import com.example.model.GameMode
import com.example.render.ArenaGLRenderer
import com.example.render.ArenaGLView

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
        runCatching { focusRequester.requestFocus() }
    }

    // Clear boost and held keys when match ends or pauses
    LaunchedEffect(isPaused, hud.matchResult) {
        if (isPaused || hud.matchResult != null) {
            pressedKeys.clear()
            onBoostHeld(false)
        }
    }

    // Subtle tactile haptics on coin pickups & eliminations
    LaunchedEffect(hud.coinsCollected) {
        if (hapticsEnabled && hud.coinsCollected > 0 && !isPaused && hud.matchResult == null) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    LaunchedEffect(hud.kills) {
        if (hapticsEnabled && hud.kills > 0 && !isPaused && hud.matchResult == null) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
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
                    .background(
                        Brush.radialGradient(
                            0.65f to Color.Transparent,
                            1.0f to Color(0x55FF2E54),
                        )
                    )
            )
        }

        // Adaptive HUD Overlay
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(12.dp),
        ) {
            val isCompactWidth = maxWidth < 380.dp
            val isShortHeight = maxHeight < 460.dp
            val leaderboardMaxW = if (isCompactWidth) 154.dp else 196.dp
            val minimapSize = if (isCompactWidth || isShortHeight) 66.dp else 80.dp
            val boostButtonSize = if (isShortHeight) 84.dp else 98.dp

            // Top-Left: Live Leaderboard with rank medal dots
            Surface(
                modifier = Modifier.align(Alignment.TopStart).widthIn(max = leaderboardMaxW),
                color = Color(0xBF080D19),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color(0xFF283856)),
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "TOP ARENA",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Text(
                            text = "#${hud.playerRank}/${hud.totalSnakes}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    hud.leaderboard.forEachIndexed { idx, entry ->
                        val medalColor = when (idx) {
                            0 -> Color(0xFFFFC845)
                            1 -> Color(0xFFCBD5E1)
                            2 -> Color(0xFFE07A38)
                            else -> Color(0xFF64748B)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (entry.isPlayer) Color(0x2800E5A3) else Color.Transparent)
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(medalColor)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "${idx + 1}. ${entry.name.take(10)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (entry.isPlayer) FontWeight.Bold else FontWeight.Normal,
                                    color = if (entry.isPlayer) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                            }
                            Text(
                                text = "${entry.score}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (entry.isPlayer) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Top-Center: Score, Length, Coins, Timer + Kill Feed Callout
            Column(
                modifier = Modifier.align(Alignment.TopCenter),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = Color(0xCC080D19),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, Color(0xFF283856)),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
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
                                HudMetric("TIME", String.format(java.util.Locale.US, "%d:%02d", m, s), if (rem <= 15) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        // Integrated slim boost energy gauge bar
                        Box(
                            modifier = Modifier
                                .width(150.dp)
                                .height(3.dp)
                                .padding(horizontal = 8.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF1A2438)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(hud.boostFraction.coerceIn(0f, 1f))
                                    .background(
                                        if (hud.isBoosting) MaterialTheme.colorScheme.tertiary
                                        else MaterialTheme.colorScheme.primary
                                    ),
                            )
                        }
                        Spacer(Modifier.height(3.dp))
                    }
                }

                AnimatedVisibility(
                    visible = hud.killFeedText != null,
                    enter = fadeIn() + scaleIn(initialScale = 0.85f),
                    exit = fadeOut(),
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xE02A1215),
                        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.tertiary),
                    ) {
                        Text(
                            text = hud.killFeedText.orEmpty(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                }
            }

            // Top-Right: Tactical Radar Minimap & Pause
            Row(
                modifier = Modifier.align(Alignment.TopEnd),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xBF080D19),
                    border = BorderStroke(1.25.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)),
                ) {
                    Canvas(modifier = Modifier.size(minimapSize).padding(6.dp)) {
                        val r = size.minDimension / 2f
                        val c = Offset(size.width / 2f, size.height / 2f)
                        drawCircle(color = Color(0x3800D4FF), radius = r, center = c, style = Stroke(width = 1.5f))
                        drawCircle(color = Color(0x2200D4FF), radius = r * 0.55f, center = c, style = Stroke(width = 1f))
                        drawLine(color = Color(0x2200D4FF), start = Offset(c.x - r, c.y), end = Offset(c.x + r, c.y), strokeWidth = 1f)
                        drawLine(color = Color(0x2200D4FF), start = Offset(c.x, c.y - r), end = Offset(c.x, c.y + r), strokeWidth = 1f)
                        for (dot in hud.minimapDots) {
                            val px = c.x + dot.normX * (r - 3f)
                            val pz = c.y + dot.normZ * (r - 3f)
                            if (dot.isPlayer) {
                                drawCircle(
                                    color = Color(0x4400E5A3),
                                    radius = 8f,
                                    center = Offset(px, pz),
                                )
                            }
                            drawCircle(
                                color = Color(dot.colorArgb),
                                radius = if (dot.isPlayer) 4.6f else if (dot.isRareFood) 3.2f else 2.5f,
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
                        .background(Color(0xBF080D19))
                        .border(1.dp, Color(0xFF283856), CircleShape)
                        .testTag("pause_button"),
                ) {
                    Icon(Icons.Filled.Pause, contentDescription = "Pause", tint = MaterialTheme.colorScheme.onSurface)
                }
            }

            // Controls Layer (when alive & unpaused)
            if (!isPaused && hud.matchResult == null) {
                // Generous Left/Bottom Virtual Joystick Steer Zone
                VirtualJoystick(
                    floating = floatingJoystick,
                    onDirectionAngle = onSteerAngle,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(0.58f)
                        .fillMaxHeight(0.68f)
                        .testTag("virtual_joystick"),
                )

                // Right Tactile Boost Button
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 14.dp, bottom = 14.dp),
                ) {
                    BoostPadButton(
                        buttonSize = boostButtonSize,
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
    val density = LocalDensity.current
    val maxRadius = remember(density) { with(density) { 48.dp.toPx() } }
    val deadzone = remember(density) { with(density) { 2.5.dp.toPx() } }
    val knobRadius = remember(density) { with(density) { 19.dp.toPx() } }
    val ringStroke = remember(density) { with(density) { 1.75.dp.toPx() } }
    val lineStroke = remember(density) { with(density) { 2.75.dp.toPx() } }

    var centerOffset by remember { mutableStateOf<Offset?>(null) }
    var knobOffset by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = modifier
            .pointerInput(floating, maxRadius, deadzone) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val fixedCenter = Offset(
                        (size.width * 0.28f).coerceAtLeast(maxRadius * 1.35f),
                        (size.height * 0.76f).coerceAtMost(size.height - maxRadius * 1.25f),
                    )
                    val center = if (floating) down.position else fixedCenter
                    centerOffset = center
                    val startDelta = down.position - center
                    val startDist = Math3D.dist(startDelta.x, startDelta.y)
                    knobOffset = if (startDist > maxRadius) {
                        Offset(startDelta.x / startDist * maxRadius, startDelta.y / startDist * maxRadius)
                    } else {
                        startDelta
                    }
                    if (!floating && startDist > deadzone) {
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
                        val dist = Math3D.dist(raw.x, raw.y)
                        knobOffset = if (dist > maxRadius) {
                            Offset(raw.x / dist * maxRadius, raw.y / dist * maxRadius)
                        } else {
                            raw
                        }
                        if (dist > deadzone) {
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
            val baseCenter = centerOffset ?: Offset(
                (size.width * 0.28f).coerceAtLeast(maxRadius * 1.35f),
                (size.height * 0.76f).coerceAtMost(size.height - maxRadius * 1.25f),
            )
            // Outer radar ring & inner guide ring
            drawCircle(
                color = Color(0x2800E5A3),
                radius = maxRadius,
                center = baseCenter,
            )
            drawCircle(
                color = Color(0x9900E5A3),
                radius = maxRadius,
                center = baseCenter,
                style = Stroke(width = ringStroke),
            )
            drawCircle(
                color = Color(0x3800D4FF),
                radius = maxRadius * 0.52f,
                center = baseCenter,
                style = Stroke(width = ringStroke * 0.7f),
            )
            val knobCenter = baseCenter + knobOffset
            if (knobOffset != Offset.Zero) {
                val deg = Math.toDegrees(
                    kotlin.math.atan2(knobOffset.y.toDouble(), knobOffset.x.toDouble())
                ).toFloat()
                drawArc(
                    color = Color(0xFF2CFFBD),
                    startAngle = deg - 30f,
                    sweepAngle = 60f,
                    useCenter = false,
                    topLeft = Offset(baseCenter.x - maxRadius, baseCenter.y - maxRadius),
                    size = androidx.compose.ui.geometry.Size(maxRadius * 2f, maxRadius * 2f),
                    style = Stroke(width = ringStroke * 2.2f, cap = StrokeCap.Round),
                )
                drawLine(
                    color = Color(0xAA00E5A3),
                    start = baseCenter,
                    end = knobCenter,
                    strokeWidth = lineStroke,
                    cap = StrokeCap.Round,
                )
            }
            // Glossy thumb knob with inner core highlight
            drawCircle(
                color = Color(0x4800E5A3),
                radius = knobRadius * 1.25f,
                center = knobCenter,
            )
            drawCircle(
                color = Color(0xE800E5A3),
                radius = knobRadius,
                center = knobCenter,
            )
            drawCircle(
                color = Color(0xDDFFFFFF),
                radius = knobRadius * 0.34f,
                center = knobCenter,
            )
        }
    }
}

@Composable
private fun BoostPadButton(
    buttonSize: Dp,
    isBoosting: Boolean,
    energyFraction: Float,
    onBoostHeld: (Boolean) -> Unit,
) {
    val activeColor = if (isBoosting) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
    val density = LocalDensity.current
    val trackStroke = remember(density) { with(density) { 3.5.dp.toPx() } }
    val arcStroke = remember(density) { with(density) { 4.dp.toPx() } }
    Box(
        modifier = Modifier
            .size(buttonSize)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    if (isBoosting) listOf(Color(0xFFFFE066), Color(0xFFD99B00))
                    else listOf(Color(0xCC13203A), Color(0xCC070D19))
                )
            )
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        onBoostHeld(true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            onBoostHeld(false)
                        }
                    }
                )
            }
            .testTag("boost_button"),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                color = activeColor.copy(alpha = 0.25f),
                style = Stroke(width = trackStroke),
            )
            drawArc(
                color = activeColor,
                startAngle = -90f,
                sweepAngle = 360f * energyFraction,
                useCenter = false,
                style = Stroke(width = arcStroke, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Filled.Bolt,
                contentDescription = "Boost",
                tint = if (isBoosting) Color(0xFF070B14) else activeColor,
                modifier = Modifier.size(34.dp),
            )
            Text(
                text = "BOOST",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                color = if (isBoosting) Color(0xFF070B14) else Color.White,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
