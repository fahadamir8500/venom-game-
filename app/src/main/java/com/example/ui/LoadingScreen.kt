package com.example.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun LoadingScreen(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val entranceProgress = remember { Animatable(0f) }
    val loadProgress = remember { Animatable(0f) }
    var dismissed by remember { mutableStateOf(false) }

    fun finishOnce() {
        if (!dismissed) {
            dismissed = true
            onFinished()
        }
    }

    LaunchedEffect(Unit) {
        try {
            launch {
                entranceProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 680, easing = FastOutSlowInEasing),
                )
            }
            loadProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 1750, easing = FastOutSlowInEasing),
            )
            delay(120L)
        } finally {
            finishOnce()
        }
    }

    val infinite = rememberInfiniteTransition(label = "venom_loading_anim")

    // Gentle serpentine breathing & swaying float
    val breathCycle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breath",
    )
    val headSway by infinite.animateFloat(
        initialValue = -2.2f,
        targetValue = 2.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "sway",
    )
    val auraPulse by infinite.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "aura",
    )
    // Periodic luminous eye blink / flare cycle
    val eyePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "eye_blink",
    )
    val eyeOpen = when {
        eyePhase in 0.72f..0.77f -> 0.14f
        eyePhase in 0.77f..0.82f -> 1.0f
        else -> 0.78f + 0.22f * auraPulse
    }

    val ent = entranceProgress.value
    val snakeScale = (0.82f + 0.18f * ent) * (0.985f + 0.03f * breathCycle)
    val snakeOffsetY = (1f - ent) * 28f - breathCycle * 7f

    val interactionSource = remember { MutableInteractionSource() }
    val blockModifier = if (!dismissed) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
        ) {
            if (loadProgress.value >= 0.30f) {
                finishOnce()
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(blockModifier)
            .background(
                Brush.radialGradient(
                    0.0f to Color(0xFF0E1B2B),
                    0.55f to Color(0xFF070C17),
                    1.0f to Color(0xFF04060D),
                )
            )
            .safeDrawingPadding()
            .testTag("loading_screen"),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            val isLandscape = maxWidth > maxHeight
            val isShortLandscape = isLandscape && maxHeight < 430.dp
            val mascotSize = when {
                isShortLandscape -> minOf(maxWidth * 0.28f, maxHeight * 0.44f).coerceIn(112.dp, 200.dp)
                isLandscape -> minOf(maxWidth * 0.36f, maxHeight * 0.50f).coerceIn(150.dp, 300.dp)
                else -> minOf(maxWidth * 0.72f, maxHeight * 0.46f).coerceIn(170.dp, 340.dp)
            }
            val titleSize = when {
                isShortLandscape -> 30.sp
                isLandscape -> 38.sp
                else -> 48.sp
            }

            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                // Isolated transparent-background dragon serpent mascot + dynamic aura + animated glowing eyes
                Box(
                    modifier = Modifier
                        .size(mascotSize)
                        .graphicsLayer {
                            alpha = ent
                            scaleX = snakeScale
                            scaleY = snakeScale
                            translationY = snakeOffsetY
                            rotationZ = headSway
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    // Soft ambient energy aura behind the transparent dragon serpent (never a rectangle)
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        if (size.minDimension <= 1f) return@Canvas
                        val center = Offset(size.width * 0.5f, size.height * 0.48f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                0.0f to Color(0xFF00E5A3).copy(alpha = 0.28f * auraPulse),
                                0.45f to Color(0xFF00D4FF).copy(alpha = 0.14f * auraPulse),
                                0.78f to Color(0xFF00E5A3).copy(alpha = 0.04f * auraPulse),
                                1.0f to Color.Transparent,
                                center = center,
                                radius = size.minDimension * 0.52f,
                            ),
                            center = center,
                            radius = size.minDimension * 0.52f,
                        )
                    }

                    Image(
                        painter = painterResource(id = R.drawable.img_venom_loading_snake),
                        contentDescription = "Venom Dragon Serpent",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )

                    // Blinking & pulsing emerald-gold glowing eyes aligned cleanly to dragon eye sockets
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        if (size.minDimension <= 1f) return@Canvas
                        val leftEye = Offset(size.width * 0.461f, size.height * 0.254f)
                        val rightEye = Offset(size.width * 0.536f, size.height * 0.263f)
                        val r = size.minDimension * 0.036f
                        for (pos in arrayOf(leftEye, rightEye)) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    0.0f to Color(0xFFE8FFF5).copy(alpha = 0.85f * eyeOpen),
                                    0.35f to Color(0xFF00FFAA).copy(alpha = 0.65f * eyeOpen),
                                    1.0f to Color.Transparent,
                                    center = pos,
                                    radius = r * 1.45f,
                                ),
                                radius = r * 1.45f,
                                center = pos,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(if (isShortLandscape) 4.dp else if (isLandscape) 8.dp else 14.dp))

                // Metallic VENOM typography directly beneath the dragon serpent
                Text(
                    text = "VENOM",
                    style = TextStyle(
                        brush = Brush.verticalGradient(
                            0.0f to Color(0xFFF8FAFC),
                            0.42f to Color(0xFF94A3B8),
                            0.55f to Color(0xFFE2E8F0),
                            1.0f to Color(0xFF00E5A3),
                        ),
                        fontSize = titleSize,
                        fontWeight = FontWeight.Black,
                        letterSpacing = if (isShortLandscape) 7.sp else 9.sp,
                        shadow = Shadow(
                            color = Color(0xFF00E5A3).copy(alpha = 0.72f * auraPulse),
                            offset = Offset(0f, 3f),
                            blurRadius = 22f,
                        ),
                    ),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .alpha(ent)
                        .testTag("loading_venom_title"),
                )

                Text(
                    text = "SERPENT ARENA",
                    style = MaterialTheme.typography.labelLarge.copy(
                        letterSpacing = 4.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.90f * ent),
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(if (isShortLandscape) 10.dp else if (isLandscape) 14.dp else 24.dp))

                // Smooth animated progress bar
                val pct = (loadProgress.value * 100).toInt().coerceIn(0, 100)
                Column(
                    modifier = Modifier
                        .widthIn(max = 260.dp)
                        .fillMaxWidth(0.75f)
                        .alpha(ent),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF131D30)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(loadProgress.value.coerceIn(0.03f, 1f))
                                .clip(CircleShape)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            Color(0xFF00E5A3),
                                            Color(0xFF00D4FF),
                                            Color(0xFFFFC845),
                                        )
                                    )
                                ),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (pct < 98) "AWAKENING ARENA • $pct%" else "READY TO STRIKE",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.8.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
