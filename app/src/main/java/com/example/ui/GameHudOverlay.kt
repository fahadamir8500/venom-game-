package com.example.ui

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.minimumInteractiveComponentSize
import kotlin.math.ceil
import kotlin.math.roundToInt
import com.example.engine.ArenaHudSnapshot
import com.example.engine.Math3D
import com.example.model.GameMode
import com.example.model.SkillType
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
    onActivateSkill: (SkillType) -> Unit = {},
    onTogglePause: () -> Unit,
    onCycleSpectator: (Int) -> Unit = {},
    onLeaveSpectator: () -> Unit = {},
    onRespawnBt: () -> Unit = {},
    onRestart: () -> Unit,
    onExitToMenu: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    BackHandler {
        when {
            hud.matchResult != null -> onExitToMenu()
            hud.isSpectating && !isPaused -> onTogglePause()
            else -> onTogglePause()
        }
    }

    // Keyboard WASD / Arrow / Space / Escape state
    val pressedKeys = remember { mutableSetOf<Int>() }
    fun updateKeyboardSteer() {
        if (hud.isSpectating) return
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

    // Clear boost and held keys when match ends, enters spectator mode, or pauses
    LaunchedEffect(isPaused, hud.isSpectating, hud.matchResult) {
        if (isPaused || hud.isSpectating || hud.matchResult != null) {
            pressedKeys.clear()
            onBoostHeld(false)
        }
    }

    // Subtle tactile haptics on coin pickups & eliminations (throttled to avoid binder-IPC stutter on big loot bursts)
    val lastHapticMs = remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    LaunchedEffect(hud.coinsCollected) {
        if (hapticsEnabled && hud.coinsCollected > 0 && !isPaused && !hud.isSpectating && hud.matchResult == null) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastHapticMs.longValue >= 95L) {
                lastHapticMs.longValue = now
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }
    LaunchedEffect(hud.kills) {
        if (hapticsEnabled && hud.kills > 0 && !isPaused && !hud.isSpectating && hud.matchResult == null) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastHapticMs.longValue >= 120L) {
                lastHapticMs.longValue = now
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            }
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
                        if (hud.isSpectating) {
                            when (code) {
                                AndroidKeyEvent.KEYCODE_A, AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                                    onCycleSpectator(-1)
                                    return@onPreviewKeyEvent true
                                }
                                AndroidKeyEvent.KEYCODE_D, AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                    onCycleSpectator(1)
                                    return@onPreviewKeyEvent true
                                }
                            }
                            return@onPreviewKeyEvent false
                        }
                        if (code == AndroidKeyEvent.KEYCODE_SPACE || code == AndroidKeyEvent.KEYCODE_BUTTON_A) {
                            onBoostHeld(true)
                            return@onPreviewKeyEvent true
                        }
                        pressedKeys.add(code)
                        updateKeyboardSteer()
                    }
                    KeyEventType.KeyUp -> {
                        if (hud.isSpectating) return@onPreviewKeyEvent false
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

        // Compact screen-space BOSS tag centered cleanly above live Boss crown
        if ((hud.bossAlive || (hud.bossDefeatedLabelActive && hud.bossSlayerAlive)) && hud.bossOnScreen && hud.matchResult == null && !isPaused) {
            val isDefeatedBanner = !hud.bossAlive || (hud.bossDefeatedLabelActive && hud.bossBadgeIsSlayer)
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val px = (hud.bossScreenNormX.coerceIn(0.06f, 0.94f) * constraints.maxWidth)
                val py = (hud.bossScreenNormY.coerceIn(0.08f, 0.88f) * constraints.maxHeight)
                val density = LocalDensity.current
                val marginPx = remember(density) { with(density) { 6.dp.roundToPx() } }
                val verticalGapPx = remember(density) { with(density) { 2.dp.roundToPx() } }
                val fallbackW = remember(density, isDefeatedBanner) {
                    with(density) { if (isDefeatedBanner) 96.dp.roundToPx() else 46.dp.roundToPx() }
                }
                val fallbackH = remember(density) { with(density) { 16.dp.roundToPx() } }
                var badgeSize by remember(isDefeatedBanner) { mutableStateOf(IntSize.Zero) }
                val badgeW = if (badgeSize.width > 0) badgeSize.width else fallbackW
                val badgeH = if (badgeSize.height > 0) badgeSize.height else fallbackH
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (isDefeatedBanner) Color(0xCC0A221C) else Color(0xC8240710),
                    border = BorderStroke(0.8.dp, if (isDefeatedBanner) Color(0xFF00E5A3) else Color(0xFFFF3A52)),
                    modifier = Modifier
                        .onSizeChanged { badgeSize = it }
                        .offset {
                            IntOffset(
                                x = (px - badgeW * 0.5f).roundToInt()
                                    .coerceIn(marginPx, (constraints.maxWidth - badgeW - marginPx).coerceAtLeast(marginPx)),
                                y = (py - badgeH - verticalGapPx).roundToInt()
                                    .coerceIn(marginPx, (constraints.maxHeight - badgeH - marginPx).coerceAtLeast(marginPx)),
                            )
                        }
                        .testTag("boss_floating_label"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 5.5.dp, vertical = 1.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        BossCrownIcon(
                            tint = Color(0xFFFFD54F),
                            jewelColor = if (isDefeatedBanner) Color(0xFF00E5A3) else Color(0xFFFF3A52),
                            modifier = Modifier.size(10.dp),
                        )
                        Text(
                            text = if (isDefeatedBanner) "BOSS DEFEATED" else "BOSS",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.5.sp,
                                lineHeight = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.5.sp,
                            ),
                            color = if (isDefeatedBanner) Color(0xFF6EF5C8) else Color(0xFFFFD54F),
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Crisp floating +XX score popup near the player head (matches Snake Lite reference)
        val popupText = hud.scorePopupText
        if (popupText != null && hud.scorePopupAlpha > 0.01f && hud.matchResult == null && !isPaused) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val px = (hud.scorePopupScreenNormX.coerceIn(0.10f, 0.90f) * constraints.maxWidth)
                val riseProgress = (1f - hud.scorePopupAlpha).coerceIn(0f, 1f)
                val py = (hud.scorePopupScreenNormY.coerceIn(0.12f, 0.84f) * constraints.maxHeight) - riseProgress * 34f
                val density = LocalDensity.current
                val halfW = remember(density) { with(density) { 28.dp.toPx() } }
                val baseOffY = remember(density) { with(density) { 22.dp.toPx() } }
                Text(
                    text = popupText,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        shadow = androidx.compose.ui.graphics.Shadow(
                            color = Color(0xCC000000),
                            offset = androidx.compose.ui.geometry.Offset(0f, 2f),
                            blurRadius = 6f,
                        ),
                    ),
                    color = Color(0xFFFFEA70).copy(alpha = hud.scorePopupAlpha.coerceIn(0f, 1f)),
                    maxLines = 1,
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                x = (px - halfW).roundToInt().coerceIn(8, (constraints.maxWidth - 72).coerceAtLeast(8)),
                                y = (py - baseOffY).roundToInt().coerceIn(8, (constraints.maxHeight - 36).coerceAtLeast(8)),
                            )
                        }
                        .testTag("floating_score_popup"),
                )
            }
        }

        // Adaptive Non-Overlapping HUD Overlay
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            val isCompactWidth = maxWidth < 460.dp
            val isShortHeight = maxHeight < 430.dp
            val isNarrowWideHud = maxWidth < 680.dp
            val leaderboardMaxW = when {
                isCompactWidth -> 144.dp
                isShortHeight || isNarrowWideHud -> 162.dp
                else -> 186.dp
            }
            val minimapSize = if (isCompactWidth || isShortHeight) 56.dp else 66.dp
            val boostButtonSize = if (isShortHeight) 78.dp else 90.dp
            val skillButtonSize = if (isShortHeight) 52.dp else 58.dp
            val joystickRadius = if (isShortHeight) 40.dp else 48.dp
            val showAliveCounter = mode.isMultiplayer || mode == GameMode.ARENA_BATTLE

            // TOP-LEFT CORNER: Compact Leaderboard + Compact 1-line Boss Banner underneath (nothing in top-center)
            Column(
                modifier = Modifier.align(Alignment.TopStart),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                LeaderboardHudCard(
                    hud = hud,
                    showAliveCounter = showAliveCounter,
                    maxRows = if (isShortHeight) 3 else 4,
                    modifier = Modifier.widthIn(max = leaderboardMaxW),
                )
                BossStatusHudPill(
                    hud = hud,
                    modifier = Modifier.widthIn(max = leaderboardMaxW + 26.dp),
                )
            }

            // TOP-RIGHT CORNER: Compact Score/Stats + Small Radar Minimap + Pause, with short corner notifications below
            Column(
                modifier = Modifier.align(Alignment.TopEnd),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ScoreStatusHudPill(
                        hud = hud,
                        showAliveCounter = showAliveCounter,
                        compact = true,
                    )
                    RadarMinimapSurface(hud = hud, minimapSize = minimapSize)
                    PauseHudButton(onTogglePause = onTogglePause)
                }
                val showStandardKillFeed = hud.killFeedText != null && hud.killFeedText != hud.bossDefeatedBannerText
                KillFeedBanner(if (showStandardKillFeed) hud.killFeedText else null)
            }

            // COMPACT TOP-CENTER NOTIFICATION: Semi-transparent Boss Defeat banner clear of gameplay & HUD corners
            BossDefeatedToast(
                message = if (!isPaused && hud.matchResult == null) hud.bossDefeatedBannerText else null,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 4.dp),
            )

            // Active 5X Score Multiplier live countdown pill (compact & non-blocking)
            val isScore5xActive = !isPaused &&
                hud.matchResult == null &&
                hud.activeSkillId == SkillType.SCORE_5X.id &&
                hud.activeSkillRemainingSec > 0.05f
            AnimatedVisibility(
                visible = isScore5xActive,
                enter = fadeIn(animationSpec = tween(180)) + scaleIn(initialScale = 0.80f, animationSpec = tween(220)),
                exit = fadeOut(animationSpec = tween(260)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (!hud.bossDefeatedBannerText.isNullOrBlank()) 44.dp else 6.dp),
            ) {
                val remSec = ceil(hud.activeSkillRemainingSec.toDouble()).toInt().coerceAtLeast(1)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0x9E261A00),
                    border = BorderStroke(1.dp, Color(0xCCFFC107)),
                    modifier = Modifier.testTag("score_5x_active_badge"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = skillIcon(SkillType.SCORE_5X),
                            contentDescription = "5X Score Multiplier Active",
                            tint = Color(0xFFFFD54F),
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "5X SCORE • ${remSec}s",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.7.sp,
                            ),
                            color = Color(0xFFFFE082),
                            maxLines = 1,
                        )
                    }
                }
            }

            // Controls Layer (when alive & unpaused) OR Spectator Deck (when eliminated in Battle Royale)
            if (!isPaused && hud.matchResult == null) {
                if (hud.isSpectating) {
                    SpectatorHudBar(
                        hud = hud,
                        showRespawn = mode == GameMode.BLUETOOTH_MULTIPLAYER || hud.isEndlessMode,
                        onRespawn = onRespawnBt,
                        onCycleSpectator = onCycleSpectator,
                        onLeaveSpectator = onLeaveSpectator,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .widthIn(max = 540.dp)
                            .fillMaxWidth(),
                    )
                } else {
                    // Left/Bottom Virtual Joystick Steer Zone sized cleanly below HUD
                    VirtualJoystick(
                        floating = floatingJoystick,
                        joystickRadiusDp = joystickRadius,
                        onDirectionAngle = onSteerAngle,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(0.36f)
                            .fillMaxHeight(if (isShortHeight) 0.48f else 0.52f)
                            .testTag("virtual_joystick"),
                    )

                    // Bottom-Right Corner: Single Collected Skill Slot right next to Tactile Boost Button
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 8.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        SkillSlotHudButton(
                            hud = hud,
                            buttonSize = skillButtonSize,
                            onTriggerSkill = { skill ->
                                if (hapticsEnabled) {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                                onActivateSkill(skill)
                            },
                        )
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
        }

        // Pause Overlay
        if (isPaused && hud.matchResult == null) {
            val pauseBackdropSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xCC070B14))
                    .clickable(interactionSource = pauseBackdropSource, indication = null) {}
                    .safeDrawingPadding(),
                contentAlignment = Alignment.Center,
            ) {
                Card(
                    modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth().padding(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                ) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("GAME PAUSED", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                        Text(mode.title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(2.dp))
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

        // Compact Landscape Game Over / Victory Summary Modal (always fits without scrolling)
        val result = hud.matchResult
        if (result != null) {
            val gameOverBackdropSource = remember { MutableInteractionSource() }
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xD4070B14))
                    .clickable(interactionSource = gameOverBackdropSource, indication = null) {}
                    .safeDrawingPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                val useSingleRowStats = maxWidth >= 460.dp
                Card(
                    modifier = Modifier.widthIn(max = 580.dp).fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xF0101829)),
                    border = BorderStroke(
                        2.dp,
                        if (result.victory) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        // Top Compact Banner: Crest + Verdict on Left, Rank + Earned Coins Pills on Right
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                if (result.victory) {
                                    BossCrownIcon(modifier = Modifier.size(34.dp))
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.EmojiEvents,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(32.dp),
                                    )
                                }
                                Column {
                                    Text(
                                        text = if (result.victory) "ARENA VICTORY!" else "MATCH OVER",
                                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                                        color = if (result.victory) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = result.reason,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    GoldCoinEmblem(modifier = Modifier.size(15.dp))
                                    Text(
                                        text = "+${result.coinsEarned}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.tertiary,
                                    )
                                }
                            }
                        }

                        // Compact Horizontal 1x6 Stats Strip (or 2x3 on very narrow screens)
                        if (useSingleRowStats) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SummaryStat("SCORE", "${result.finalScore}", Modifier.weight(1f))
                                SummaryStat("RANK", "#${result.finalRank}/${result.totalContenders}", Modifier.weight(1f))
                                SummaryStat("LENGTH", "${result.maxLength}", Modifier.weight(1f))
                                SummaryStat("TIME", "${result.survivalSeconds}s", Modifier.weight(1f))
                                SummaryStat("KILLS", "${result.kills}", Modifier.weight(1f))
                                SummaryStat("COINS", "+${result.coinsEarned}", Modifier.weight(1f))
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SummaryStat("SCORE", "${result.finalScore}", Modifier.weight(1f))
                                    SummaryStat("RANK", "#${result.finalRank}/${result.totalContenders}", Modifier.weight(1f))
                                    SummaryStat("LENGTH", "${result.maxLength}", Modifier.weight(1f))
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SummaryStat("TIME", "${result.survivalSeconds}s", Modifier.weight(1f))
                                    SummaryStat("KILLS", "${result.kills}", Modifier.weight(1f))
                                    SummaryStat("COINS", "+${result.coinsEarned}", Modifier.weight(1f))
                                }
                            }
                        }

                        // Always-Visible Action Buttons Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = onExitToMenu,
                                modifier = Modifier.weight(1f).height(48.dp).testTag("game_over_menu_button"),
                            ) {
                                Icon(Icons.Filled.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("MAIN MENU", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            }
                            Button(
                                onClick = onRestart,
                                modifier = Modifier.weight(1f).height(48.dp).testTag("play_again_button"),
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (mode.isMultiplayer) "LOBBY" else "PLAY AGAIN", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SkillSlotHudButton(
    hud: ArenaHudSnapshot,
    buttonSize: Dp,
    onTriggerSkill: (SkillType) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeSkill = SkillType.fromId(hud.activeSkillId)?.takeIf { hud.activeSkillRemainingSec > 0.05f }
    val heldSkill = hud.heldSkill
    val displaySkill = activeSkill ?: heldSkill
    val accent = displaySkill?.let { Color(it.accentHex) } ?: Color(0xFF475569)
    val canActivate = activeSkill == null && heldSkill != null && hud.skillCooldownRemainingSec <= 0.05f
    val density = LocalDensity.current
    val ringStroke = remember(density) { with(density) { 3.dp.toPx() } }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(buttonSize)
            .clip(CircleShape)
            .background(
                when {
                    activeSkill != null -> accent.copy(alpha = 0.26f)
                    canActivate -> Color(0x8C101B2E)
                    heldSkill != null -> Color(0x780B1220)
                    else -> Color(0x5C080D19)
                }
            )
            .border(
                width = if (activeSkill != null || canActivate) 1.5.dp else 0.9.dp,
                color = when {
                    activeSkill != null -> accent
                    canActivate -> accent.copy(alpha = 0.85f)
                    else -> Color(0x4D283856)
                },
                shape = CircleShape,
            )
            .clickable(enabled = canActivate) {
                heldSkill?.let(onTriggerSkill)
            }
            .testTag("hud_skill_slot"),
        contentAlignment = Alignment.Center,
    ) {
        if (activeSkill != null) {
            val frac = if (hud.activeSkillDurationSec > 0.05f) {
                (hud.activeSkillRemainingSec / hud.activeSkillDurationSec).coerceIn(0f, 1f)
            } else 0f
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawArc(
                    color = accent,
                    startAngle = -90f,
                    sweepAngle = 360f * frac,
                    useCenter = false,
                    style = Stroke(width = ringStroke, cap = StrokeCap.Round),
                )
            }
            val rem = ceil(hud.activeSkillRemainingSec.toDouble()).toInt().coerceAtLeast(1)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = skillIcon(activeSkill),
                    contentDescription = activeSkill.displayName,
                    tint = accent,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = "${rem}s",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.ExtraBold),
                    color = accent,
                )
            }
        } else if (heldSkill != null) {
            val onCooldown = hud.skillCooldownRemainingSec > 0.05f
            val shortLabel = when (heldSkill) {
                SkillType.SHIELD -> "SHIELD"
                SkillType.GHOST -> "GHOST"
                SkillType.SPEED -> "SURGE"
                SkillType.MAGNET -> "MAGNET"
                SkillType.FAT -> "FAT"
                SkillType.HEALING -> "HEAL"
                SkillType.SCORE_5X -> "5X"
                SkillType.MYSTERY -> "MYSTERY"
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = skillIcon(heldSkill),
                    contentDescription = heldSkill.displayName,
                    tint = if (onCooldown) Color(0xFF64748B) else accent,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = if (onCooldown) {
                        "${ceil(hud.skillCooldownRemainingSec.toDouble()).toInt().coerceAtLeast(1)}s"
                    } else {
                        shortLabel
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.ExtraBold),
                    color = if (onCooldown) Color.White else accent,
                    maxLines = 1,
                )
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Filled.Bolt,
                    contentDescription = "Skill pickup slot empty",
                    tint = Color(0x5594A3B8),
                    modifier = Modifier.size(19.dp),
                )
                Text(
                    text = "SKILL",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, letterSpacing = 0.6.sp),
                    color = Color(0x6694A3B8),
                )
            }
        }
    }
}

@Composable
private fun LeaderboardHudCard(
    hud: ArenaHudSnapshot,
    showAliveCounter: Boolean,
    maxRows: Int = 4,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = Color(0x6E080D19),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(0.8.dp, Color(0x4D283856)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (showAliveCounter) "SURVIVORS" else "TOP ARENA",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (showAliveCounter) "${hud.aliveCount}/${hud.totalContenders}" else "#${hud.playerRank}/${hud.totalSnakes}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            hud.leaderboard.take(maxRows).forEachIndexed { idx, entry ->
                val isBossEntry = entry.isBoss
                val medalColor = when {
                    isBossEntry -> Color(0xFFFF3A52)
                    idx == 0 -> Color(0xFFFFC845)
                    idx == 1 -> Color(0xFFCBD5E1)
                    idx == 2 -> Color(0xFFE07A38)
                    else -> Color(0xFF64748B)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(5.dp))
                        .background(
                            when {
                                entry.isPlayer -> Color(0x2800E5A3)
                                isBossEntry -> Color(0x26FF3A52)
                                else -> Color.Transparent
                            }
                        )
                        .padding(horizontal = 3.dp, vertical = 1.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(medalColor)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "${idx + 1}. ${entry.name}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            fontWeight = if (entry.isPlayer || isBossEntry) FontWeight.Bold else FontWeight.Normal,
                            color = when {
                                entry.isPlayer -> MaterialTheme.colorScheme.primary
                                isBossEntry -> Color(0xFFFFB74D)
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "${entry.score}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                        color = if (entry.isPlayer) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ScoreStatusHudPill(
    hud: ArenaHudSnapshot,
    showAliveCounter: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = Color(0x70080D19),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(0.8.dp, Color(0x4D283856)),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                modifier = Modifier.padding(
                    horizontal = if (compact) 9.dp else 12.dp,
                    vertical = 4.dp,
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 11.dp),
            ) {
                HudMetric("SCORE", "${hud.score}", MaterialTheme.colorScheme.primary)
                HudMetric("LEN", "${hud.length}", MaterialTheme.colorScheme.secondary)
                if (showAliveCounter) {
                    HudMetric(
                        label = "ALIVE",
                        value = "${hud.aliveCount}/${hud.totalContenders}",
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GoldCoinEmblem(modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(
                            "${hud.coinsCollected}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
                val rem = hud.remainingSeconds
                if (rem != null) {
                    val m = rem / 60
                    val s = rem % 60
                    HudMetric(
                        label = "TIME",
                        value = String.format(java.util.Locale.US, "%d:%02d", m, s),
                        color = if (rem <= 15) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            val gaugeColor by animateColorAsState(
                targetValue = if (hud.isBoosting) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                animationSpec = tween(durationMillis = 140),
                label = "boost_gauge_color",
            )
            // Slim integrated boost energy gauge bar
            Box(
                modifier = Modifier
                    .widthIn(min = 90.dp, max = 140.dp)
                    .fillMaxWidth(0.65f)
                    .height(2.5.dp)
                    .padding(horizontal = 6.dp)
                    .clip(CircleShape)
                    .background(Color(0x661A2438)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(hud.boostFraction.coerceIn(0f, 1f))
                        .background(gaugeColor),
                )
            }
            Spacer(Modifier.height(3.dp))
        }
    }
}

@Composable
private fun RadarMinimapSurface(
    hud: ArenaHudSnapshot,
    minimapSize: Dp,
) {
    Surface(
        shape = CircleShape,
        color = Color(0x6E080D19),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
    ) {
        Canvas(modifier = Modifier.size(minimapSize).padding(5.dp)) {
            val r = size.minDimension / 2f
            val c = Offset(size.width / 2f, size.height / 2f)
            drawCircle(color = Color(0x3800D4FF), radius = r, center = c, style = Stroke(width = 1.5f))
            drawCircle(color = Color(0x2200D4FF), radius = r * 0.55f, center = c, style = Stroke(width = 1f))
            drawLine(color = Color(0x2200D4FF), start = Offset(c.x - r, c.y), end = Offset(c.x + r, c.y), strokeWidth = 1f)
            drawLine(color = Color(0x2200D4FF), start = Offset(c.x, c.y - r), end = Offset(c.x, c.y + r), strokeWidth = 1f)
            for (dot in hud.minimapDots) {
                val px = c.x + dot.normX * (r - 3f)
                val pz = c.y + dot.normZ * (r - 3f)
                when {
                    dot.isObstacle -> {
                        val boxSize = 5.0f
                        drawRect(
                            color = Color(dot.colorArgb),
                            topLeft = Offset(px - boxSize * 0.5f, pz - boxSize * 0.5f),
                            size = Size(boxSize, boxSize),
                        )
                    }
                    dot.isPlayer -> {
                        drawCircle(
                            color = Color(0x4400E5A3),
                            radius = 7.5f,
                            center = Offset(px, pz),
                        )
                        drawCircle(
                            color = Color(dot.colorArgb),
                            radius = 4.4f,
                            center = Offset(px, pz),
                        )
                    }
                    else -> {
                        drawCircle(
                            color = Color(dot.colorArgb),
                            radius = if (dot.isRareFood) 3.0f else 2.3f,
                            center = Offset(px, pz),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PauseHudButton(onTogglePause: () -> Unit) {
    IconButton(
        onClick = onTogglePause,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(Color(0x70080D19))
            .border(0.8.dp, Color(0x4D283856), CircleShape)
            .testTag("pause_button"),
    ) {
        Icon(Icons.Filled.Pause, contentDescription = "Pause", tint = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun BossStatusHudPill(
    hud: ArenaHudSnapshot,
    modifier: Modifier = Modifier,
) {
    val bossName = hud.bossName ?: if (hud.bossDefeatedName != null) hud.bossDefeatedName else return
    val isLive = hud.bossAlive
    val borderColor by animateColorAsState(
        targetValue = if (isLive) Color(0xCCFF3A52) else Color(0x882ED573),
        animationSpec = tween(durationMillis = 220),
        label = "boss_pill_border",
    )
    val bgColor by animateColorAsState(
        targetValue = if (isLive) Color(0x7A210A12) else Color(0x6E0A1D18),
        animationSpec = tween(durationMillis = 220),
        label = "boss_pill_bg",
    )
    val shortBossName = remember(bossName) {
        bossName.removePrefix("BOSS ").trim().ifEmpty { bossName }
    }

    Surface(
        modifier = modifier.testTag("boss_status_pill"),
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = BorderStroke(0.9.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            BossCrownIcon(
                tint = if (isLive) Color(0xFFFFD54F) else Color(0xFF2CFFBD),
                jewelColor = if (isLive) Color(0xFFFF3A52) else Color(0xFF00E5A3),
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = if (isLive) {
                    "BOSS $shortBossName • #${hud.bossRank}"
                } else {
                    "BOSS DEFEATED"
                },
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                color = if (isLive) Color(0xFFFFD54F) else Color(0xFF2CFFBD),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BossDefeatedToast(
    message: String?,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = fadeIn(animationSpec = tween(220)) + scaleIn(initialScale = 0.94f, animationSpec = tween(220)),
        exit = fadeOut(animationSpec = tween(420)),
        modifier = modifier,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 224.dp)
                .testTag("boss_defeated_toast"),
            shape = RoundedCornerShape(10.dp),
            color = Color(0x660A101C),
            border = BorderStroke(0.8.dp, Color(0x88FFC845)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color(0x2EFFC845)),
                    contentAlignment = Alignment.Center,
                ) {
                    BossCrownIcon(
                        tint = Color(0xFFFFD54F),
                        jewelColor = Color(0xFFFF3A52),
                        modifier = Modifier.size(11.dp),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    Text(
                        text = "BOSS DEFEATED!",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp,
                        ),
                        color = Color(0xFF6EF5C8),
                        maxLines = 1,
                    )
                    Text(
                        text = message.orEmpty(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Color(0xFFFFE599),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun KillFeedBanner(killFeedText: String?) {
    AnimatedVisibility(
        visible = killFeedText != null,
        enter = fadeIn() + scaleIn(initialScale = 0.90f),
        exit = fadeOut(),
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = Color(0x6B0B1322),
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)),
        ) {
            Text(
                text = killFeedText.orEmpty(),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun SpectatorHudBar(
    hud: ArenaHudSnapshot,
    showRespawn: Boolean = false,
    onRespawn: () -> Unit = {},
    onCycleSpectator: (Int) -> Unit,
    onLeaveSpectator: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.padding(bottom = 6.dp).testTag("spectator_hud_bar"),
        color = Color(0xDC080D19),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.85f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Visibility,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "SPECTATING",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.Groups,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "${hud.aliveCount}/${hud.totalContenders} ALIVE",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(
                    onClick = { onCycleSpectator(-1) },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF13203A))
                        .border(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f), CircleShape)
                        .testTag("spectator_prev_button"),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Previous snake",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = hud.spectatedName?.takeIf { it.isNotBlank() } ?: "Survivor",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (hud.spectatedIsHuman) Color(0x33FF4057) else Color(0x3300D4FF),
                        ) {
                            Text(
                                text = if (hud.spectatedIsHuman) "PLAYER" else "AI",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                color = if (hud.spectatedIsHuman) Color(0xFFFF6B7D) else MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = "SCORE ${hud.spectatedScore} • LEN ${hud.spectatedLength}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }

                IconButton(
                    onClick = { onCycleSpectator(1) },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF13203A))
                        .border(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f), CircleShape)
                        .testTag("spectator_next_button"),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Next snake",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }

                if (showRespawn) {
                    Button(
                        onClick = onRespawn,
                        modifier = Modifier.height(48.dp).testTag("bt_respawn_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = Color(0xFF041411),
                        ),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Respawn in same match", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("RESPAWN", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold))
                    }
                }

                OutlinedButton(
                    onClick = onLeaveSpectator,
                    modifier = Modifier.height(48.dp).testTag("spectator_leave_button"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Leave match", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("LEAVE", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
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
        color = Color(0xFF172238),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Color(0xFF283856)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(value, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun VirtualJoystick(
    floating: Boolean,
    joystickRadiusDp: Dp = 48.dp,
    onDirectionAngle: (Float?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val maxRadius = remember(density, joystickRadiusDp) { with(density) { joystickRadiusDp.toPx() } }
    val deadzone = remember(density) { with(density) { 2.5.dp.toPx() } }
    val knobRadius = remember(density, joystickRadiusDp) { with(density) { (joystickRadiusDp * 0.40f).toPx() } }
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

                    try {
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
                    } finally {
                        centerOffset = null
                        knobOffset = Offset.Zero
                    }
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
    val currentOnBoostHeld by rememberUpdatedState(onBoostHeld)
    val clampedEnergy = energyFraction.coerceIn(0f, 1f)
    val targetAccent = if (isBoosting) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
    val ringColor by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(durationMillis = 150),
        label = "boost_ring_color",
    )
    val bgInner by animateColorAsState(
        targetValue = if (isBoosting) Color(0xFFFFD95E) else Color(0xCC13203A),
        animationSpec = tween(durationMillis = 150),
        label = "boost_bg_inner",
    )
    val bgOuter by animateColorAsState(
        targetValue = if (isBoosting) Color(0xFFD99500) else Color(0xCC070D19),
        animationSpec = tween(durationMillis = 150),
        label = "boost_bg_outer",
    )
    val contentTint by animateColorAsState(
        targetValue = if (isBoosting) Color(0xFF070B14) else targetAccent,
        animationSpec = tween(durationMillis = 150),
        label = "boost_icon_tint",
    )
    val labelTint by animateColorAsState(
        targetValue = if (isBoosting) Color(0xFF070B14) else Color.White,
        animationSpec = tween(durationMillis = 150),
        label = "boost_label_tint",
    )
    val density = LocalDensity.current
    val trackStroke = remember(density) { with(density) { 3.5.dp.toPx() } }
    val arcStroke = remember(density) { with(density) { 4.dp.toPx() } }
    Box(
        modifier = Modifier
            .size(buttonSize)
            .clip(CircleShape)
            .background(Brush.radialGradient(listOf(bgInner, bgOuter)))
            .border(
                width = if (isBoosting) 1.5.dp else 1.dp,
                color = ringColor.copy(alpha = if (isBoosting) 0.9f else 0.4f),
                shape = CircleShape,
            )
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    currentOnBoostHeld(true)
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            change.consume()
                        }
                    } finally {
                        currentOnBoostHeld(false)
                    }
                }
            }
            .testTag("boost_button"),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                color = ringColor.copy(alpha = 0.25f),
                style = Stroke(width = trackStroke),
            )
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = 360f * clampedEnergy,
                useCenter = false,
                style = Stroke(width = arcStroke, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Filled.Bolt,
                contentDescription = "Boost",
                tint = contentTint,
                modifier = Modifier.size(34.dp),
            )
            Text(
                text = "BOOST",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                color = labelTint,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}


