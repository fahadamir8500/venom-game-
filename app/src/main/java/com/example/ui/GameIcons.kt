package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ArenaTheme
import com.example.model.AvatarCatalog
import com.example.model.GameMode

/**
 * Custom crisp vector/Canvas emblems for stages, modes, coins, crowns, and rewards
 * so every screen features sharp, cohesive arcade iconography.
 */
@Composable
fun StageEmblemIcon(
    theme: ArenaTheme,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (size.minDimension <= 1f) return@Canvas
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = size.minDimension * 0.42f

        when (theme) {
            ArenaTheme.CLASSIC_DARK -> {
                // Hexagonal cyber shield with inner emerald core
                val shield = Path().apply {
                    moveTo(cx, cy - r)
                    lineTo(cx + r * 0.86f, cy - r * 0.45f)
                    lineTo(cx + r * 0.86f, cy + r * 0.35f)
                    lineTo(cx, cy + r)
                    lineTo(cx - r * 0.86f, cy + r * 0.35f)
                    lineTo(cx - r * 0.86f, cy - r * 0.45f)
                    close()
                }
                drawPath(shield, color = accent.copy(alpha = 0.25f))
                drawPath(shield, color = accent, style = Stroke(width = w * 0.08f, join = StrokeJoin.Round))
                drawCircle(color = Color.White.copy(alpha = 0.85f), radius = r * 0.24f, center = Offset(cx, cy))
            }

            ArenaTheme.NEON -> {
                // Dual-ring electric prism bolt
                drawCircle(
                    color = accent,
                    radius = r * 0.92f,
                    center = Offset(cx, cy),
                    style = Stroke(width = w * 0.07f),
                )
                val bolt = Path().apply {
                    moveTo(cx + r * 0.14f, cy - r * 0.68f)
                    lineTo(cx - r * 0.28f, cy + r * 0.06f)
                    lineTo(cx + r * 0.08f, cy + r * 0.06f)
                    lineTo(cx - r * 0.14f, cy + r * 0.68f)
                    lineTo(cx + r * 0.30f, cy - r * 0.06f)
                    lineTo(cx - r * 0.04f, cy - r * 0.06f)
                    close()
                }
                drawPath(bolt, color = Color(0xFFFF3CC7))
                drawPath(bolt, color = Color.White.copy(alpha = 0.85f), style = Stroke(width = w * 0.04f, join = StrokeJoin.Round))
            }

            ArenaTheme.JUNGLE -> {
                // Stylized emerald temple leaf crest
                val leaf = Path().apply {
                    moveTo(cx, cy - r * 0.95f)
                    cubicTo(cx + r * 0.95f, cy - r * 0.35f, cx + r * 0.72f, cy + r * 0.65f, cx, cy + r * 0.92f)
                    cubicTo(cx - r * 0.72f, cy + r * 0.65f, cx - r * 0.95f, cy - r * 0.35f, cx, cy - r * 0.95f)
                }
                drawPath(leaf, color = accent.copy(alpha = 0.32f))
                drawPath(leaf, color = accent, style = Stroke(width = w * 0.08f, join = StrokeJoin.Round))
                drawLine(
                    color = Color(0xFFD9FFB3),
                    start = Offset(cx, cy - r * 0.55f),
                    end = Offset(cx, cy + r * 0.72f),
                    strokeWidth = w * 0.07f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = accent,
                    start = Offset(cx, cy + r * 0.05f),
                    end = Offset(cx + r * 0.36f, cy - r * 0.25f),
                    strokeWidth = w * 0.06f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = accent,
                    start = Offset(cx, cy + r * 0.25f),
                    end = Offset(cx - r * 0.36f, cy - r * 0.05f),
                    strokeWidth = w * 0.06f,
                    cap = StrokeCap.Round,
                )
            }

            ArenaTheme.GOLDEN -> {
                // Royal 3-peak sun sanctum crown
                val crown = Path().apply {
                    moveTo(cx - r * 0.85f, cy + r * 0.55f)
                    lineTo(cx - r * 0.92f, cy - r * 0.35f)
                    lineTo(cx - r * 0.36f, cy + r * 0.08f)
                    lineTo(cx, cy - r * 0.72f)
                    lineTo(cx + r * 0.36f, cy + r * 0.08f)
                    lineTo(cx + r * 0.92f, cy - r * 0.35f)
                    lineTo(cx + r * 0.85f, cy + r * 0.55f)
                    close()
                }
                drawPath(crown, color = accent.copy(alpha = 0.34f))
                drawPath(crown, color = accent, style = Stroke(width = w * 0.08f, join = StrokeJoin.Round))
                drawCircle(color = Color(0xFFFF4D6D), radius = r * 0.16f, center = Offset(cx, cy + r * 0.20f))
            }

            ArenaTheme.SPACE -> {
                // Cosmic ringed nebula planet + star sparkle
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFE0B3FF), accent, Color(0xFF3B1278)),
                        center = Offset(cx - r * 0.15f, cy - r * 0.15f),
                        radius = r * 0.8f,
                    ),
                    radius = r * 0.54f,
                    center = Offset(cx, cy),
                )
                rotate(degrees = -24f, pivot = Offset(cx, cy)) {
                    drawOval(
                        color = Color(0xFF38BDF8),
                        topLeft = Offset(cx - r * 0.98f, cy - r * 0.24f),
                        size = Size(r * 1.96f, r * 0.48f),
                        style = Stroke(width = w * 0.075f),
                    )
                }
                drawCircle(color = Color.White, radius = r * 0.11f, center = Offset(cx + r * 0.72f, cy - r * 0.65f))
            }

            ArenaTheme.ARCTIC -> {
                // Crystalline frostbite diamond snowflake
                val crystal = Path().apply {
                    moveTo(cx, cy - r * 0.94f)
                    lineTo(cx + r * 0.56f, cy)
                    lineTo(cx, cy + r * 0.94f)
                    lineTo(cx - r * 0.56f, cy)
                    close()
                }
                drawPath(crystal, color = accent.copy(alpha = 0.30f))
                drawPath(crystal, color = Color(0xFFE0F7FF), style = Stroke(width = w * 0.08f, join = StrokeJoin.Round))
                drawLine(Color.White, Offset(cx, cy - r * 0.62f), Offset(cx, cy + r * 0.62f), strokeWidth = w * 0.06f, cap = StrokeCap.Round)
                drawLine(accent, Offset(cx - r * 0.44f, cy), Offset(cx + r * 0.44f, cy), strokeWidth = w * 0.06f, cap = StrokeCap.Round)
                drawCircle(color = Color.White, radius = r * 0.15f, center = Offset(cx, cy))
            }
        }
    }
}

@Composable
fun ModeEmblemIcon(
    mode: GameMode,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (size.minDimension <= 1f) return@Canvas
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = size.minDimension * 0.42f

        when (mode) {
            GameMode.CLASSIC_SURVIVAL -> {
                // Twin fierce viper fangs + energy spark
                val fangL = Path().apply {
                    moveTo(cx - r * 0.65f, cy - r * 0.55f)
                    lineTo(cx - r * 0.18f, cy - r * 0.55f)
                    lineTo(cx - r * 0.35f, cy + r * 0.75f)
                    close()
                }
                val fangR = Path().apply {
                    moveTo(cx + r * 0.18f, cy - r * 0.55f)
                    lineTo(cx + r * 0.65f, cy - r * 0.55f)
                    lineTo(cx + r * 0.35f, cy + r * 0.75f)
                    close()
                }
                drawPath(fangL, color = tint)
                drawPath(fangR, color = tint)
                drawCircle(color = Color(0xFFFFC845), radius = r * 0.18f, center = Offset(cx, cy - r * 0.72f))
            }

            GameMode.ARENA_BATTLE -> {
                // Crossed arena swords / crest
                drawLine(tint, Offset(cx - r * 0.72f, cy + r * 0.72f), Offset(cx + r * 0.72f, cy - r * 0.72f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
                drawLine(Color(0xFFFFC845), Offset(cx + r * 0.72f, cy + r * 0.72f), Offset(cx - r * 0.72f, cy - r * 0.72f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
                drawCircle(color = Color.White, radius = r * 0.22f, center = Offset(cx, cy))
            }

            GameMode.TIME_CHALLENGE -> {
                // Precision turbo stopwatch
                drawCircle(color = tint, radius = r * 0.78f, center = Offset(cx, cy + r * 0.08f), style = Stroke(width = w * 0.10f))
                drawLine(tint, Offset(cx - r * 0.24f, cy - r * 0.88f), Offset(cx + r * 0.24f, cy - r * 0.88f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
                drawLine(Color(0xFFFFC845), Offset(cx, cy + r * 0.08f), Offset(cx + r * 0.38f, cy - r * 0.28f), strokeWidth = w * 0.10f, cap = StrokeCap.Round)
            }

            GameMode.ENDLESS -> {
                // Infinity serpent loop
                drawCircle(color = tint, radius = r * 0.42f, center = Offset(cx - r * 0.40f, cy), style = Stroke(width = w * 0.11f))
                drawCircle(color = Color(0xFF00D4FF), radius = r * 0.42f, center = Offset(cx + r * 0.40f, cy), style = Stroke(width = w * 0.11f))
            }

            else -> {
                val tri = Path().apply {
                    moveTo(cx - r * 0.45f, cy - r * 0.68f)
                    lineTo(cx + r * 0.72f, cy)
                    lineTo(cx - r * 0.45f, cy + r * 0.68f)
                    close()
                }
                drawPath(tri, color = tint)
            }
        }
    }
}

@Composable
fun BossCrownIcon(
    tint: Color = Color(0xFFFFD54F),
    jewelColor: Color = Color(0xFFFF3A52),
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.12f, h * 0.78f)
            lineTo(w * 0.08f, h * 0.30f)
            lineTo(w * 0.32f, h * 0.52f)
            lineTo(w * 0.50f, h * 0.16f)
            lineTo(w * 0.68f, h * 0.52f)
            lineTo(w * 0.92f, h * 0.30f)
            lineTo(w * 0.88f, h * 0.78f)
            close()
        }
        drawPath(path, color = tint)
        drawPath(path, color = Color.White.copy(alpha = 0.55f), style = Stroke(width = w * 0.05f, join = StrokeJoin.Round))
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.12f, h * 0.82f),
            size = Size(w * 0.76f, h * 0.10f),
            cornerRadius = CornerRadius(h * 0.05f, h * 0.05f),
        )
        drawCircle(color = jewelColor, radius = w * 0.09f, center = Offset(w * 0.50f, h * 0.58f))
        drawCircle(color = Color.White.copy(alpha = 0.85f), radius = w * 0.032f, center = Offset(w * 0.47f, h * 0.55f))
    }
}

@Composable
fun GoldCoinEmblem(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        if (size.minDimension <= 1f) return@Canvas
        val r = size.minDimension * 0.46f
        val c = Offset(size.width * 0.5f, size.height * 0.5f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFF8C4), Color(0xFFFFC845), Color(0xFF9F5808)),
                center = Offset(c.x - r * 0.25f, c.y - r * 0.25f),
                radius = r * 1.4f,
            ),
            radius = r,
            center = c,
        )
        drawCircle(
            color = Color(0xFFFFF0AE),
            radius = r * 0.72f,
            center = c,
            style = Stroke(width = r * 0.13f),
        )
        drawLine(
            color = Color(0xFF8C4904),
            start = Offset(c.x, c.y - r * 0.36f),
            end = Offset(c.x, c.y + r * 0.36f),
            strokeWidth = r * 0.20f,
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.72f),
            radius = r * 0.14f,
            center = Offset(c.x - r * 0.32f, c.y - r * 0.32f),
        )
    }
}

fun avatarDrawableRes(avatarId: String): Int = when (avatarId) {
    "cyber" -> R.drawable.img_avatar_cyber
    "zaman" -> R.drawable.img_avatar_zaman
    "zamo" -> R.drawable.img_avatar_zamo
    "lishu" -> R.drawable.img_avatar_lishu
    else -> R.drawable.img_avatar_viper
}

@Composable
fun PlayerAvatarImage(
    avatarId: String,
    size: Dp = 38.dp,
    borderColor: Color = Color(0xFF00E5A3),
    borderWidth: Dp = 1.5.dp,
    modifier: Modifier = Modifier,
) {
    val avatar = AvatarCatalog.byId(avatarId)
    Image(
        painter = painterResource(id = avatarDrawableRes(avatar.id)),
        contentDescription = "${avatar.label} avatar",
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .border(borderWidth, borderColor, CircleShape),
    )
}
