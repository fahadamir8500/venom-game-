package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

import androidx.compose.foundation.layout.BoxScope

private class TouchRippleItem(
    val id: Long,
    val x: Float,
    val y: Float,
    val startNs: Long,
)

/**
 * Wraps screen content and observes pointer-down events on the parent container via
 * [PointerEventPass.Initial] without consuming them. Because the passive ripple Canvas
 * has no pointer input modifier, all child buttons, sliders, joystick, and boost controls
 * receive touches and mouse clicks immediately without interception.
 */
@Composable
fun TouchIndicatorHost(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val ripples = remember { mutableStateListOf<TouchRippleItem>() }
    var nextId by remember { mutableLongStateOf(1L) }
    var frameNowNs by remember { mutableLongStateOf(System.nanoTime()) }

    LaunchedEffect(ripples.size) {
        if (ripples.isEmpty()) return@LaunchedEffect
        val durationNs = 340_000_000L
        while (ripples.isNotEmpty()) {
            withFrameNanos { frameTime ->
                frameNowNs = frameTime
                var i = ripples.size - 1
                while (i >= 0) {
                    if (frameTime - ripples[i].startNs >= durationNs) {
                        ripples.removeAt(i)
                    }
                    i--
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val nowNs = System.nanoTime()
                        for (change in event.changes) {
                            if (change.changedToDownIgnoreConsumed()) {
                                if (ripples.size >= 10) {
                                    ripples.removeAt(0)
                                }
                                ripples.add(
                                    TouchRippleItem(
                                        id = nextId++,
                                        x = change.position.x,
                                        y = change.position.y,
                                        startNs = nowNs,
                                    )
                                )
                            }
                        }
                    }
                }
            },
    ) {
        content()

        // Passive ripple layer with zero pointer modifiers so child hit-testing is unaffected
        if (ripples.isNotEmpty()) {
            val durationNs = 340_000_000f
            Canvas(modifier = Modifier.fillMaxSize()) {
                val now = frameNowNs
                for (i in ripples.indices) {
                    val ripple = ripples[i]
                    val t = ((now - ripple.startNs).toFloat() / durationNs).coerceIn(0f, 1f)
                    val eased = 1f - (1f - t) * (1f - t)
                    val alpha = (1f - t) * 0.72f
                    val outerR = 10f + eased * 44f
                    val innerR = 4f + eased * 18f
                    val center = Offset(ripple.x, ripple.y)

                    drawCircle(
                        color = Color(0xFF00E5A3).copy(alpha = alpha * 0.22f),
                        radius = outerR,
                        center = center,
                    )
                    drawCircle(
                        color = Color(0xFF2CFFBD).copy(alpha = alpha),
                        radius = outerR,
                        center = center,
                        style = Stroke(width = 3.2f * (1f - t * 0.45f)),
                    )
                    drawCircle(
                        color = Color(0xFF00D4FF).copy(alpha = alpha * 0.88f),
                        radius = innerR,
                        center = center,
                        style = Stroke(width = 2.0f),
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = alpha * 0.9f),
                        radius = 4.2f * (1f - t * 0.6f),
                        center = center,
                    )
                }
            }
        }
    }
}

@Immutable
data class NotificationItem(
    val id: Long,
    val message: String,
    val isAlert: Boolean = false,
)

/**
 * Compact, translucent, non-blocking top notification stack that cleanly displays multiple
 * short messages without overlapping gameplay controls, buttons, or the center arena view.
 */
@Composable
fun NotificationBannerHost(
    incomingMessage: String?,
    onConsumedMessage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeItems = remember { mutableStateListOf<NotificationItem>() }
    var nextId by remember { mutableLongStateOf(1L) }

    LaunchedEffect(incomingMessage) {
        val msg = incomingMessage?.trim().orEmpty()
        if (msg.isNotEmpty()) {
            val isAlert = msg.contains("fail", ignoreCase = true) ||
                msg.contains("error", ignoreCase = true) ||
                msg.contains("require", ignoreCase = true) ||
                msg.contains("need", ignoreCase = true) ||
                msg.contains("closed", ignoreCase = true) ||
                msg.contains("unable", ignoreCase = true)
            // Deduplicate identical message currently visible
            activeItems.removeAll { it.message == msg }
            if (activeItems.size >= 3) {
                activeItems.removeAt(0)
            }
            activeItems.add(NotificationItem(id = nextId++, message = msg, isAlert = isAlert))
            onConsumedMessage()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(top = 8.dp, start = 16.dp, end = 16.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            activeItems.forEach { item ->
                androidx.compose.runtime.key(item.id) {
                    LaunchedEffect(item.id) {
                        delay(2600L)
                        activeItems.removeAll { it.id == item.id }
                    }
                    val accent = if (item.isAlert) Color(0xFFFF6B7D) else Color(0xFF00E5A3)
                    AnimatedVisibility(
                        visible = true,
                        enter = fadeIn() + slideInVertically { -it / 2 },
                        exit = fadeOut() + slideOutVertically { -it / 2 },
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xB3070C17),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.72f)),
                            modifier = Modifier.testTag("notification_banner_pill"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = if (item.isAlert) Icons.Filled.NotificationsActive else Icons.Filled.Info,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = item.message,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color(0xFFF1F5F9),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
