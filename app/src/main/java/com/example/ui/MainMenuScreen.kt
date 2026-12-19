package com.example.ui

import android.content.Intent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ArenaTheme
import com.example.model.GameMode
import com.example.model.UserProfile
import com.example.render.ArenaGLRenderer
import com.example.render.ArenaGLView
import com.example.viewmodel.AppScreen
import com.example.viewmodel.GameViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun MainMenuScreen(
    renderer: ArenaGLRenderer,
    profile: UserProfile?,
    selectedMode: GameMode,
    selectedArena: ArenaTheme,
    lastDailyRewardAtMs: Long = 0L,
    onSelectMode: (GameMode) -> Unit,
    onSelectArena: (ArenaTheme) -> Unit,
    onPlayClick: () -> Unit,
    onClaimDailyReward: () -> Unit = {},
    onOpenScreen: (AppScreen) -> Unit,
    onOpenShop: (Int) -> Unit = { onOpenScreen(AppScreen.SHOP) },
    onStatusMessage: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val shareGameUrl = stringResource(R.string.share_game_url)
    val onShareVenomLink: () -> Unit = {
        val shareText = "Play Venom: 3D Serpent Arena!\n" +
            "Open directly if installed: venom://play\n" +
            "Game link: $shareGameUrl"
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Venom - 3D Serpent Arena")
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        runCatching {
            context.startActivity(Intent.createChooser(shareIntent, "Share Venom Game Link"))
        }.onFailure {
            onStatusMessage("No compatible sharing app found on this device")
        }
    }

    val singleModes = listOf(
        GameMode.CLASSIC_SURVIVAL,
        GameMode.ARENA_BATTLE,
        GameMode.TIME_CHALLENGE,
        GameMode.ENDLESS,
    )

    // Keep a local clock to refresh the 24-hour Daily Reward countdown label
    var currentTimeMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lastDailyRewardAtMs) {
        currentTimeMs = System.currentTimeMillis()
        while (isActive) {
            delay(30_000L)
            currentTimeMs = System.currentTimeMillis()
        }
    }
    val elapsedSinceReward = (currentTimeMs - lastDailyRewardAtMs).coerceAtLeast(0L)
    val isDailyRewardReady = lastDailyRewardAtMs <= 0L || elapsedSinceReward >= GameViewModel.DAILY_REWARD_COOLDOWN_MS
    val remainingRewardMs = (GameViewModel.DAILY_REWARD_COOLDOWN_MS - elapsedSinceReward).coerceAtLeast(0L)
    val remainingHours = remainingRewardMs / 3_600_000L
    val remainingMinutes = ((remainingRewardMs % 3_600_000L) / 60_000L)
        .coerceAtLeast(if (remainingHours == 0L && !isDailyRewardReady) 1L else 0L)

    val pulseAnim = rememberInfiniteTransition(label = "menu_pulse")
    val playGlow by pulseAnim.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1350, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "play_glow",
    )

    Box(modifier = Modifier.fillMaxSize()) {
        // Live 3D animated serpent arena showcase — left unobscured in center viewport
        ArenaGLView(renderer = renderer, modifier = Modifier.fillMaxSize())

        // Studio stage vignette: crisp dark edge framing, crystal-clear center window
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.00f to Color(0xCC060911),
                        0.26f to Color(0x55060911),
                        0.48f to Color(0x10060911),
                        0.72f to Color(0x88060911),
                        1.00f to Color(0xEE060911),
                    )
                )
        )

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isLandscape = maxWidth > maxHeight
            val isLandscapeCompact = isLandscape && maxHeight < 480.dp
            val minViewportHeight = maxHeight

            val topHeaderBar: @Composable () -> Unit = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Player Profile Crest Pill
                    Surface(
                        onClick = { onOpenScreen(AppScreen.PROFILE_LEADERBOARD) },
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xCC0C1322),
                        border = BorderStroke(1.dp, Color(0xFF2D3F61)),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .heightIn(min = 48.dp)
                            .padding(end = 8.dp)
                            .testTag("profile_header_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlayerAvatarImage(
                                avatarId = profile?.equippedAvatar ?: "viper",
                                size = 38.dp,
                                borderColor = MaterialTheme.colorScheme.primary,
                                borderWidth = 1.6.dp,
                            )
                            Spacer(Modifier.width(9.dp))
                            Column {
                                Text(
                                    text = profile?.displayName ?: "ViperPlayer",
                                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Filled.MilitaryTech,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    Text(
                                        text = "BEST ${profile?.bestScore ?: 0}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                }
                            }
                        }
                    }

                    // Right Action Pills: Coins + Share + Settings
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            onClick = { onOpenScreen(AppScreen.SHOP) },
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xCC0C1322),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("coins_badge_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                GoldCoinEmblem(modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "${profile?.totalCoins ?: 0}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    maxLines = 1,
                                )
                                Spacer(Modifier.width(4.dp))
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Filled.Add,
                                        contentDescription = "Open Shop",
                                        tint = Color(0xFF061018),
                                        modifier = Modifier.size(13.dp),
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = onShareVenomLink,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(0xCC0C1322))
                                .border(1.dp, Color(0xFF2D3F61), CircleShape)
                                .testTag("share_game_button"),
                        ) {
                            Icon(
                                Icons.Filled.Share,
                                contentDescription = "Share Venom Link",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        IconButton(
                            onClick = { onOpenScreen(AppScreen.SETTINGS) },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(0xCC0C1322))
                                .border(1.dp, Color(0xFF2D3F61), CircleShape)
                                .testTag("settings_icon_button"),
                        ) {
                            Icon(
                                Icons.Filled.Settings,
                                contentDescription = "Settings",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            val logoEmblem: @Composable (Boolean) -> Unit = { compact ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Color(0xCC091322),
                                    Color(0xB3070D19),
                                )
                            )
                        )
                        .border(
                            1.2.dp,
                            Brush.horizontalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f),
                                    MaterialTheme.colorScheme.primary.copy(alpha = playGlow * 0.85f),
                                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f),
                                )
                            ),
                            RoundedCornerShape(22.dp),
                        )
                        .padding(
                            horizontal = if (compact) 12.dp else 14.dp,
                            vertical = if (compact) 6.dp else 8.dp,
                        )
                        .testTag("venom_logo_banner"),
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF060A13),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
                        modifier = Modifier.size(if (compact) 54.dp else 66.dp),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_venom_logo),
                            contentDescription = "Venom dragon mascot logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "VENOM",
                            style = MaterialTheme.typography.displayLarge.copy(
                                fontSize = if (compact) 26.sp else 32.sp,
                                letterSpacing = 4.sp,
                                shadow = Shadow(
                                    color = Color(0xAA00E5A3),
                                    offset = Offset(0f, 2f),
                                    blurRadius = 14f,
                                ),
                            ),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "3D SERPENT ARENA",
                            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.6.sp),
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
            }

            val commandDeck: @Composable (Modifier) -> Unit = { deckMod ->
                val dailyRewardCard: @Composable (Modifier, Boolean) -> Unit = { cardMod, compact ->
                    Surface(
                        onClick = onClaimDailyReward,
                        shape = RoundedCornerShape(16.dp),
                        color = if (isDailyRewardReady) Color(0xE61F190A) else Color(0xCC0B1220),
                        border = BorderStroke(
                            width = if (isDailyRewardReady) 1.6.dp else 1.dp,
                            color = if (isDailyRewardReady) {
                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.9f)
                            } else {
                                Color(0xFF2D3F61)
                            },
                        ),
                        modifier = cardMod
                            .height(48.dp)
                            .testTag("daily_reward_button"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = if (compact) 10.dp else 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (isDailyRewardReady) {
                                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.22f)
                                            } else {
                                                Color(0xFF152036)
                                            }
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Filled.CardGiftcard,
                                        contentDescription = stringResource(R.string.daily_reward),
                                        tint = if (isDailyRewardReady) {
                                            MaterialTheme.colorScheme.tertiary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.daily_reward).uppercase(),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = if (compact) 10.sp else 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = if (isDailyRewardReady) {
                                        MaterialTheme.colorScheme.tertiary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            Spacer(Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = if (isDailyRewardReady) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    Color(0xFF172238)
                                },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (isDailyRewardReady) {
                                        GoldCoinEmblem(modifier = Modifier.size(13.dp))
                                        Spacer(Modifier.width(3.dp))
                                        Text(
                                            text = if (compact) "+100" else "+100 COINS",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = Color(0xFF1B1404),
                                            maxLines = 1,
                                        )
                                    } else {
                                        Text(
                                            text = "${remainingHours}H ${remainingMinutes}M",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                val multiplayerCard: @Composable (Modifier, Boolean) -> Unit = { cardMod, compact ->
                    Surface(
                        onClick = { onOpenScreen(AppScreen.MULTIPLAYER) },
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xD90A1829),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.85f)),
                        modifier = cardMod
                            .height(48.dp)
                            .testTag("multiplayer_button"),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                Icons.Filled.Bluetooth,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(3.dp))
                            Icon(
                                Icons.Filled.Groups,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (compact) "MULTIPLAYER" else "MULTIPLAYER • 20-SNAKE ROYALE",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = if (compact) 11.sp else 12.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = MaterialTheme.colorScheme.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Column(
                    modifier = deckMod,
                    verticalArrangement = Arrangement.spacedBy(if (isLandscapeCompact) 6.dp else 8.dp),
                ) {
                    // Wide Stage Selector Cards (no clipped titles)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                    ) {
                        items(ArenaTheme.entries, key = { it.id }) { arena ->
                            val isSelected = selectedArena == arena
                            val accent = Color(arena.accentHex)
                            val stageFeature = when (arena) {
                                ArenaTheme.CLASSIC_DARK -> "Obsidian Arena"
                                ArenaTheme.NEON -> "Plasma Circuit"
                                ArenaTheme.JUNGLE -> "Emerald Wilds"
                                ArenaTheme.GOLDEN -> "Golden Sanctum"
                                ArenaTheme.SPACE -> "Astral Void"
                                ArenaTheme.ARCTIC -> "Frozen Citadel"
                            }
                            Surface(
                                onClick = { onSelectArena(arena) },
                                shape = RoundedCornerShape(15.dp),
                                color = if (isSelected) accent.copy(alpha = 0.22f) else Color(0xCC0B1220),
                                border = BorderStroke(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) accent else Color(0xFF283856),
                                ),
                                modifier = Modifier
                                    .widthIn(min = if (isLandscapeCompact) 154.dp else 166.dp)
                                    .height(if (isLandscapeCompact) 48.dp else 54.dp)
                                    .testTag("arena_card_${arena.id}"),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(
                                                    accent.copy(alpha = if (isSelected) 0.16f else 0.06f),
                                                    Color.Transparent,
                                                )
                                            )
                                        )
                                        .padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(accent.copy(alpha = 0.18f))
                                            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(9.dp)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        StageEmblemIcon(
                                            theme = arena,
                                            accent = accent,
                                            modifier = Modifier.size(19.dp),
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = arena.displayName,
                                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                                            color = if (isSelected) accent else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                        Text(
                                            text = stageFeature,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Wide Game Mode Selector Strip (no clipped titles)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                    ) {
                        items(singleModes, key = { it.id }) { mode ->
                            val isSelected = selectedMode == mode
                            val modeTag = when (mode) {
                                GameMode.CLASSIC_SURVIVAL -> "SURVIVAL"
                                GameMode.ARENA_BATTLE -> "SHRINKING RING"
                                GameMode.TIME_CHALLENGE -> "2 MIN RUSH"
                                GameMode.ENDLESS -> "NO LIMIT"
                                else -> ""
                            }
                            Surface(
                                onClick = { onSelectMode(mode) },
                                shape = RoundedCornerShape(15.dp),
                                color = if (isSelected) Color(0xE00C2B27) else Color(0xCC0B1220),
                                border = BorderStroke(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else Color(0xFF283856),
                                ),
                                modifier = Modifier
                                    .widthIn(min = 158.dp)
                                    .heightIn(min = 48.dp)
                                    .testTag("mode_card_${mode.id}"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
                                                else Color(0xFF152036)
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        ModeEmblemIcon(
                                            mode = mode,
                                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = mode.title,
                                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                        Text(
                                            text = modeTag,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Glossy 3D Arcade PLAY CTA (clickable spans full button bounds)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (isLandscapeCompact) 48.dp else 56.dp)
                            .shadow(
                                elevation = (10 * playGlow).dp,
                                shape = RoundedCornerShape(18.dp),
                                ambientColor = MaterialTheme.colorScheme.primary,
                                spotColor = MaterialTheme.colorScheme.primary,
                            )
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF007D58))
                            .clickable(onClick = onPlayClick)
                            .padding(bottom = 3.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color(0xFF2CFFBD),
                                        Color(0xFF00D998),
                                        Color(0xFF00AD78),
                                    )
                                )
                            )
                            .testTag("play_now_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = Color(0xFF041411),
                                modifier = Modifier.size(26.dp),
                            )
                            Spacer(Modifier.width(7.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.play_now),
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontSize = if (isLandscapeCompact) 15.sp else 17.sp,
                                        letterSpacing = 1.5.sp,
                                    ),
                                    color = Color(0xFF041411),
                                )
                                Text(
                                    text = "${selectedMode.title.uppercase()} • ${selectedArena.displayName.uppercase()}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                    color = Color(0xCC041411),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // Daily Reward + Multiplayer Row (compact side-by-side on landscape so full deck fits cleanly)
                    if (isLandscape) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            dailyRewardCard(Modifier.weight(1f), true)
                            multiplayerCard(Modifier.weight(1f), true)
                        }
                    } else {
                        dailyRewardCard(Modifier.fillMaxWidth(), false)
                        multiplayerCard(Modifier.fillMaxWidth(), false)
                    }

                    // 5-Icon Bottom Studio Navigation Dock: Shop | Skins | Skills | Ranks | Invite
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xD90B111F),
                        border = BorderStroke(1.dp, Color(0xFF283856)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            MenuDockItem(
                                icon = Icons.Filled.ShoppingBag,
                                label = "Shop",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.weight(1f).testTag("shop_nav_button"),
                                onClick = { onOpenShop(0) },
                            )
                            MenuDockItem(
                                icon = Icons.Filled.Palette,
                                label = "Skins",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f).testTag("customize_nav_button"),
                                onClick = { onOpenShop(1) },
                            )
                            MenuDockItem(
                                icon = Icons.Filled.AutoAwesome,
                                label = "Skills",
                                tint = Color(0xFFFFB74D),
                                modifier = Modifier.weight(1f).testTag("skills_nav_button"),
                                onClick = { onOpenScreen(AppScreen.SKILLS) },
                            )
                            MenuDockItem(
                                icon = Icons.Filled.EmojiEvents,
                                label = "Ranks",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.weight(1f).testTag("ranks_nav_button"),
                                onClick = { onOpenScreen(AppScreen.PROFILE_LEADERBOARD) },
                            )
                            MenuDockItem(
                                icon = Icons.Filled.Share,
                                label = "Invite",
                                tint = Color(0xFFA78BFA),
                                modifier = Modifier.weight(1f).testTag("share_game_link_pill"),
                                onClick = onShareVenomLink,
                            )
                        }
                    }
                }
            }

            if (isLandscape) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    topHeaderBar()
                    Row(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.weight(0.39f).fillMaxHeight(),
                            contentAlignment = Alignment.TopStart,
                        ) {
                            logoEmblem(isLandscapeCompact)
                        }
                        Box(
                            modifier = Modifier.weight(0.61f).fillMaxHeight(),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            Column(
                                modifier = Modifier
                                    .widthIn(max = 560.dp)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                commandDeck(Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = minViewportHeight)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    // TOP SECTION: Gamer Header + Venom Emblem
                    Column(
                        modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        topHeaderBar()
                        Spacer(Modifier.height(10.dp))
                        logoEmblem(false)
                    }

                    // CENTER LIVE 3D SHOWCASE BREATHING SPACE
                    Spacer(modifier = Modifier.heightIn(min = 24.dp))

                    // BOTTOM COMMAND DECK
                    commandDeck(Modifier.widthIn(max = 560.dp).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun MenuDockItem(
    icon: ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(13.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}
