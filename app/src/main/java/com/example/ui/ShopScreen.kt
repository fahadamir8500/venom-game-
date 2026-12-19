package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.CosmeticCatalog
import com.example.model.SnakeSkin
import com.example.model.UserProfile
import com.example.render.ArenaGLRenderer
import com.example.render.ArenaGLView

@Composable
fun ShopScreen(
    renderer: ArenaGLRenderer,
    profile: UserProfile?,
    onSelectSkin: (String) -> Unit,
    onSelectEye: (String) -> Unit,
    onSelectAccessory: (String) -> Unit,
    onSelectTrail: (String) -> Unit,
    onPreviewCosmetics: (skinId: String?, eyeId: String?, accessoryId: String?, trailId: String?) -> Unit = { _, _, _, _ -> },
    onResetPreview: () -> Unit = {},
    onBack: () -> Unit,
    initialTab: Int = 0,
) {
    BackHandler { onBack() }

    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 3)) }
    val tabs = listOf("Skins", "Eyes", "Headwear", "Trails")
    val coins = profile?.totalCoins ?: 0L

    var previewSkinId by remember(profile?.equippedSkin) {
        mutableStateOf(profile?.equippedSkin ?: "emerald_viper")
    }
    var previewEyeId by remember(profile?.equippedEye) {
        mutableStateOf(profile?.equippedEye ?: "classic_reptile")
    }
    var previewAccessoryId by remember(profile?.equippedAccessory) {
        mutableStateOf(profile?.equippedAccessory ?: "none")
    }
    var previewTrailId by remember(profile?.equippedTrail) {
        mutableStateOf(profile?.equippedTrail ?: "standard_spark")
    }

    LaunchedEffect(previewSkinId, previewEyeId, previewAccessoryId, previewTrailId) {
        onPreviewCosmetics(previewSkinId, previewEyeId, previewAccessoryId, previewTrailId)
    }

    DisposableEffect(Unit) {
        onDispose { onResetPreview() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(48.dp).testTag("shop_back_button"),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                    )
                }
                Text(
                    text = "VENOM CUSTOMIZATION",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GoldCoinEmblem(modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("$coins", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
                }
            }
        }

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val isWideLayout = maxWidth > maxHeight || maxWidth >= 600.dp
            val availHeight = maxHeight

            // Resolve active previewed item metadata for bottom action bar
            val previewMeta = when (selectedTab) {
                0 -> {
                    val item = CosmeticCatalog.skinById(previewSkinId)
                    Triple(item.name, item.costCoins, (profile?.unlockedSkins?.contains(item.id) == true) to (profile?.equippedSkin == item.id))
                }
                1 -> {
                    val item = CosmeticCatalog.eyeById(previewEyeId)
                    Triple(item.name, item.costCoins, (profile?.unlockedEyes?.contains(item.id) == true) to (profile?.equippedEye == item.id))
                }
                2 -> {
                    val item = CosmeticCatalog.accessoryById(previewAccessoryId)
                    Triple(item.name, item.costCoins, (profile?.unlockedAccessories?.contains(item.id) == true) to (profile?.equippedAccessory == item.id))
                }
                else -> {
                    val item = CosmeticCatalog.trailById(previewTrailId)
                    Triple(item.name, item.costCoins, (profile?.unlockedTrails?.contains(item.id) == true) to (profile?.equippedTrail == item.id))
                }
            }
            val previewItemName = previewMeta.first
            val previewItemCost = previewMeta.second
            val previewUnlocked = previewMeta.third.first
            val previewEquipped = previewMeta.third.second
            val previewCanAfford = coins >= previewItemCost

            val applyPreviewItem: () -> Unit = {
                when (selectedTab) {
                    0 -> onSelectSkin(previewSkinId)
                    1 -> onSelectEye(previewEyeId)
                    2 -> onSelectAccessory(previewAccessoryId)
                    else -> onSelectTrail(previewTrailId)
                }
            }

            val previewStage: @Composable (Modifier) -> Unit = { previewMod ->
                Column(
                    modifier = previewMod,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.large),
                    ) {
                        ArenaGLView(
                            renderer = renderer,
                            modifier = Modifier.fillMaxSize(),
                            enableTouchOrbit = true,
                        )
                        Surface(
                            modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                            color = Color(0xB8070B14),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (previewEquipped) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                else MaterialTheme.colorScheme.secondary.copy(alpha = 0.75f),
                            ),
                        ) {
                            Text(
                                text = if (previewEquipped) "EQUIPPED • $previewItemName" else "PREVIEW • $previewItemName",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (previewEquipped) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                        }
                        Surface(
                            modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp),
                            color = Color(0x99070B14),
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.TouchApp, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Drag to rotate 3D snake preview", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }

                    // Live Preview Action Bar — test before buying or equip with 1 tap
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF101829),
                        border = BorderStroke(1.dp, Color(0xFF283856)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = previewItemName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = when {
                                        previewEquipped -> "Currently Equipped on Arena Snake"
                                        previewUnlocked -> "Unlocked • Tap Equip to use in Arena"
                                        else -> "Live 3D Preview • $previewItemCost Coins"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            when {
                                previewEquipped -> {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(5.dp))
                                            Text("EQUIPPED", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                                previewUnlocked -> {
                                    Button(
                                        onClick = applyPreviewItem,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.secondary,
                                            contentColor = Color(0xFF061018),
                                        ),
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("shop_preview_equip_button"),
                                    ) {
                                        Text("EQUIP", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                                else -> {
                                    Button(
                                        onClick = applyPreviewItem,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (previewCanAfford) MaterialTheme.colorScheme.tertiary else Color(0xFF1F2B44),
                                            contentColor = if (previewCanAfford) Color(0xFF1B1404) else MaterialTheme.colorScheme.onSurfaceVariant,
                                        ),
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("shop_preview_buy_button"),
                                    ) {
                                        if (previewCanAfford) {
                                            GoldCoinEmblem(modifier = Modifier.size(15.dp))
                                        } else {
                                            Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(15.dp))
                                        }
                                        Spacer(Modifier.width(5.dp))
                                        Text("BUY $previewItemCost", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val catalogPane: @Composable (Modifier) -> Unit = { listMod ->
                val sortedSkins = remember { CosmeticCatalog.skins.sortedByDescending { it.isLegendary } }
                Column(modifier = listMod) {
                    TabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.primary,
                    ) {
                        tabs.forEachIndexed { index, title ->
                            Tab(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                modifier = Modifier.testTag("shop_tab_${title.lowercase()}"),
                                text = {
                                    Text(
                                        title,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        when (selectedTab) {
                            0 -> items(
                                items = sortedSkins,
                                key = { it.id },
                            ) { skin ->
                                val unlocked = profile?.unlockedSkins?.contains(skin.id) == true
                                val equipped = profile?.equippedSkin == skin.id
                                val isPreviewed = previewSkinId == skin.id
                                val finishLabel = when (skin.patternType) {
                                    3 -> "Molten Energy Wave"
                                    4 -> "Blazing Flame Pattern"
                                    5 -> "Crystal Frost Pattern"
                                    6 -> "Shadow Eclipse Aura"
                                    7 -> "Lightning Volt Arcs"
                                    8 -> "Toxic Bio-Acid Glow"
                                    9 -> "Astral Starfield Coat"
                                    10 -> "Solar Dragon Armor"
                                    11 -> "Sakura Dragon Pearls"
                                    12 -> "Emerald Apex Dragon"
                                    else -> if (skin.metallic > 0.7f) "Metallic Finish" else if (skin.emissive > 0.4f) "Glow Finish" else "Scaled Finish"
                                }
                                CosmeticItemCard(
                                    title = skin.name,
                                    subtitle = if (skin.isLegendary) finishLabel else "${skin.category} • $finishLabel",
                                    swatch = Color(skin.primaryRgb[0], skin.primaryRgb[1], skin.primaryRgb[2]),
                                    accentSwatch = Color(skin.secondaryRgb[0], skin.secondaryRgb[1], skin.secondaryRgb[2]),
                                    patternType = skin.patternType,
                                    categoryIcon = skinCategoryIcon(skin),
                                    isLegendary = skin.isLegendary,
                                    cost = skin.costCoins,
                                    unlocked = unlocked,
                                    equipped = equipped,
                                    isPreviewed = isPreviewed,
                                    canAfford = coins >= skin.costCoins,
                                    tag = "shop_skin_${skin.id}",
                                    onPreviewClick = { previewSkinId = skin.id },
                                    onActionClick = {
                                        previewSkinId = skin.id
                                        onSelectSkin(skin.id)
                                    },
                                )
                            }
                            1 -> items(CosmeticCatalog.eyes, key = { it.id }) { eye ->
                                val unlocked = profile?.unlockedEyes?.contains(eye.id) == true
                                val equipped = profile?.equippedEye == eye.id
                                val isPreviewed = previewEyeId == eye.id
                                CosmeticItemCard(
                                    title = eye.name,
                                    subtitle = if (eye.glowStrength > 0.5f) "Emissive Luminous Pupils" else "Natural Reptile Gaze",
                                    swatch = Color(eye.irisRgb[0], eye.irisRgb[1], eye.irisRgb[2]),
                                    accentSwatch = Color(eye.scleraRgb[0], eye.scleraRgb[1], eye.scleraRgb[2]),
                                    cost = eye.costCoins,
                                    unlocked = unlocked,
                                    equipped = equipped,
                                    isPreviewed = isPreviewed,
                                    canAfford = coins >= eye.costCoins,
                                    tag = "shop_eye_${eye.id}",
                                    onPreviewClick = { previewEyeId = eye.id },
                                    onActionClick = {
                                        previewEyeId = eye.id
                                        onSelectEye(eye.id)
                                    },
                                )
                            }
                            2 -> items(CosmeticCatalog.accessories, key = { it.id }) { acc ->
                                val unlocked = profile?.unlockedAccessories?.contains(acc.id) == true
                                val equipped = profile?.equippedAccessory == acc.id
                                val isPreviewed = previewAccessoryId == acc.id
                                CosmeticItemCard(
                                    title = acc.name,
                                    subtitle = if (acc.id == "none") "Clean aerodynamic head" else "3D Headgear Ornament",
                                    swatch = Color(acc.rgb[0], acc.rgb[1], acc.rgb[2]),
                                    accentSwatch = MaterialTheme.colorScheme.secondary,
                                    cost = acc.costCoins,
                                    unlocked = unlocked,
                                    equipped = equipped,
                                    isPreviewed = isPreviewed,
                                    canAfford = coins >= acc.costCoins,
                                    tag = "shop_acc_${acc.id}",
                                    onPreviewClick = { previewAccessoryId = acc.id },
                                    onActionClick = {
                                        previewAccessoryId = acc.id
                                        onSelectAccessory(acc.id)
                                    },
                                )
                            }
                            else -> items(CosmeticCatalog.trails, key = { it.id }) { trail ->
                                val unlocked = profile?.unlockedTrails?.contains(trail.id) == true
                                val equipped = profile?.equippedTrail == trail.id
                                val isPreviewed = previewTrailId == trail.id
                                CosmeticItemCard(
                                    title = trail.name,
                                    subtitle = "Boost energy particle & glow trail",
                                    swatch = Color(trail.rgb[0], trail.rgb[1], trail.rgb[2]),
                                    accentSwatch = MaterialTheme.colorScheme.primary,
                                    cost = trail.costCoins,
                                    unlocked = unlocked,
                                    equipped = equipped,
                                    isPreviewed = isPreviewed,
                                    canAfford = coins >= trail.costCoins,
                                    tag = "shop_trail_${trail.id}",
                                    onPreviewClick = { previewTrailId = trail.id },
                                    onActionClick = {
                                        previewTrailId = trail.id
                                        onSelectTrail(trail.id)
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (isWideLayout) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    previewStage(Modifier.weight(0.46f).fillMaxHeight())
                    catalogPane(Modifier.weight(0.54f).fillMaxHeight())
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    previewStage(
                        Modifier
                            .fillMaxWidth()
                            .height(if (availHeight < 600.dp) 180.dp else 235.dp)
                            .padding(horizontal = 16.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    catalogPane(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

private fun skinCategoryIcon(skin: SnakeSkin): ImageVector = when {
    skin.isLegendary -> Icons.Filled.WorkspacePremium
    skin.patternType == 4 -> Icons.Filled.Whatshot
    skin.patternType == 5 -> Icons.Filled.AcUnit
    skin.patternType == 6 -> Icons.Filled.NightsStay
    skin.patternType == 2 || skin.patternType == 7 -> Icons.Filled.Bolt
    skin.patternType == 8 -> Icons.Filled.Science
    skin.patternType == 9 -> Icons.Filled.AutoAwesome
    else -> Icons.Filled.Shield
}

@Composable
private fun CosmeticItemCard(
    title: String,
    subtitle: String,
    swatch: Color,
    accentSwatch: Color,
    patternType: Int = -1,
    categoryIcon: ImageVector? = null,
    isLegendary: Boolean = false,
    cost: Int,
    unlocked: Boolean,
    equipped: Boolean,
    isPreviewed: Boolean = false,
    canAfford: Boolean,
    tag: String,
    onPreviewClick: () -> Unit,
    onActionClick: () -> Unit,
) {
    val cardContainer = when {
        equipped -> Color(0xFF0D2B28)
        isPreviewed -> Color(0xFF13243B)
        isLegendary -> Color(0xFF1D1712)
        else -> Color(0xFF131B2E)
    }
    val cardBorderColor = when {
        equipped -> MaterialTheme.colorScheme.primary
        isPreviewed -> MaterialTheme.colorScheme.secondary
        isLegendary -> Color(0xFFFFB830)
        else -> Color(0xFF283856)
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPreviewClick)
            .testTag(tag),
        colors = CardDefaults.cardColors(containerColor = cardContainer),
        border = BorderStroke(
            width = if (equipped || isPreviewed || isLegendary) 2.dp else 1.dp,
            color = cardBorderColor,
        ),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (patternType >= 0) {
                SkinPatternSwatch(
                    primary = swatch,
                    secondary = accentSwatch,
                    patternType = patternType,
                    isLegendary = isLegendary,
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(swatch)
                        .padding(3.dp),
                    contentAlignment = Alignment.BottomEnd,
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(accentSwatch)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                if (isLegendary) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0x33FFC845),
                        border = BorderStroke(1.dp, Color(0xFFFFC845).copy(alpha = 0.75f)),
                        modifier = Modifier.padding(bottom = 4.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            BossCrownIcon(modifier = Modifier.size(11.dp))
                            Text(
                                text = "ULTIMATE LEGENDARY",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 1.sp,
                                ),
                                color = Color(0xFFFFD54F),
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isLegendary) {
                        BossCrownIcon(modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                    } else if (categoryIcon != null) {
                        Icon(
                            imageVector = categoryIcon,
                            contentDescription = null,
                            tint = accentSwatch,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = when {
                            equipped -> MaterialTheme.colorScheme.primary
                            isPreviewed -> MaterialTheme.colorScheme.secondary
                            isLegendary -> Color(0xFFFFE082)
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            when {
                equipped -> {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = "Equipped", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("EQUIPPED", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                unlocked -> {
                    Surface(
                        onClick = onActionClick,
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("${tag}_action"),
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "EQUIP",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }
                }
                else -> {
                    Surface(
                        onClick = onActionClick,
                        shape = MaterialTheme.shapes.small,
                        color = if (canAfford) MaterialTheme.colorScheme.tertiaryContainer else Color(0xFF0B101D),
                        border = BorderStroke(1.dp, if (canAfford) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f) else Color(0xFF283856)),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("${tag}_action"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (canAfford) {
                                GoldCoinEmblem(modifier = Modifier.size(16.dp))
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "BUY $cost",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (canAfford) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SkinPatternSwatch(
    primary: Color,
    secondary: Color,
    patternType: Int,
    isLegendary: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF080D18),
        border = BorderStroke(
            width = if (isLegendary) 1.75.dp else 1.25.dp,
            color = if (isLegendary) Color(0xFFFFC845) else secondary.copy(alpha = 0.7f),
        ),
        modifier = Modifier.size(50.dp),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(primary, primary.copy(alpha = 0.78f), Color(0xFF090E1A)),
                    start = Offset.Zero,
                    end = Offset(w, h),
                )
            )
            when (patternType) {
                1 -> {
                    val p = Path().apply {
                        moveTo(w * 0.18f, h * 0.62f)
                        lineTo(w * 0.50f, h * 0.30f)
                        lineTo(w * 0.82f, h * 0.62f)
                    }
                    drawPath(p, color = secondary, style = Stroke(width = 5f, cap = StrokeCap.Round))
                }
                2 -> {
                    drawLine(secondary, Offset(w * 0.14f, h * 0.35f), Offset(w * 0.86f, h * 0.35f), strokeWidth = 4f, cap = StrokeCap.Round)
                    drawLine(secondary, Offset(w * 0.14f, h * 0.66f), Offset(w * 0.62f, h * 0.66f), strokeWidth = 4f, cap = StrokeCap.Round)
                    drawCircle(secondary, radius = 5f, center = Offset(w * 0.78f, h * 0.66f))
                }
                3 -> {
                    drawLine(Color.White.copy(alpha = 0.85f), Offset(w * 0.15f, h * 0.80f), Offset(w * 0.82f, h * 0.18f), strokeWidth = 6f, cap = StrokeCap.Round)
                    drawLine(secondary.copy(alpha = 0.6f), Offset(w * 0.36f, h * 0.88f), Offset(w * 0.88f, h * 0.38f), strokeWidth = 3f, cap = StrokeCap.Round)
                }
                4 -> {
                    val p = Path().apply {
                        moveTo(w * 0.24f, h * 0.80f)
                        lineTo(w * 0.42f, h * 0.24f)
                        lineTo(w * 0.55f, h * 0.56f)
                        lineTo(w * 0.72f, h * 0.20f)
                        lineTo(w * 0.80f, h * 0.80f)
                    }
                    drawPath(p, color = secondary, style = Stroke(width = 4.5f, cap = StrokeCap.Round))
                }
                5 -> {
                    drawLine(secondary, Offset(w * 0.50f, h * 0.16f), Offset(w * 0.50f, h * 0.84f), strokeWidth = 3.5f, cap = StrokeCap.Round)
                    drawLine(secondary, Offset(w * 0.18f, h * 0.50f), Offset(w * 0.82f, h * 0.50f), strokeWidth = 3.5f, cap = StrokeCap.Round)
                    drawLine(Color.White.copy(alpha = 0.8f), Offset(w * 0.26f, h * 0.26f), Offset(w * 0.74f, h * 0.74f), strokeWidth = 2.5f)
                }
                6 -> {
                    drawCircle(color = Color(0xFF04060D), radius = w * 0.28f, center = Offset(w * 0.50f, h * 0.50f))
                    drawCircle(color = secondary, radius = w * 0.29f, center = Offset(w * 0.50f, h * 0.50f), style = Stroke(width = 3.5f))
                }
                7 -> {
                    val bolt = Path().apply {
                        moveTo(w * 0.58f, h * 0.14f)
                        lineTo(w * 0.34f, h * 0.52f)
                        lineTo(w * 0.54f, h * 0.52f)
                        lineTo(w * 0.40f, h * 0.86f)
                    }
                    drawPath(bolt, color = secondary, style = Stroke(width = 4.5f, cap = StrokeCap.Round))
                }
                8 -> {
                    drawCircle(secondary, radius = 6.5f, center = Offset(w * 0.34f, h * 0.36f))
                    drawCircle(secondary, radius = 5f, center = Offset(w * 0.68f, h * 0.44f))
                    drawCircle(secondary.copy(alpha = 0.85f), radius = 6f, center = Offset(w * 0.48f, h * 0.70f))
                }
                9 -> {
                    drawCircle(secondary.copy(alpha = 0.45f), radius = w * 0.30f, center = Offset(w * 0.50f, h * 0.50f), style = Stroke(width = 2.5f))
                    drawCircle(Color.White, radius = 3.5f, center = Offset(w * 0.30f, h * 0.28f))
                    drawCircle(secondary, radius = 4.2f, center = Offset(w * 0.68f, h * 0.34f))
                    drawCircle(Color.White, radius = 3.0f, center = Offset(w * 0.58f, h * 0.72f))
                }
                10 -> {
                    // Zamo golden dragon crest & energy waves
                    val crest = Path().apply {
                        moveTo(w * 0.20f, h * 0.24f)
                        lineTo(w * 0.38f, h * 0.48f)
                        lineTo(w * 0.50f, h * 0.18f)
                        lineTo(w * 0.62f, h * 0.48f)
                        lineTo(w * 0.80f, h * 0.24f)
                    }
                    drawPath(crest, color = secondary, style = Stroke(width = 4.5f, cap = StrokeCap.Round))
                    drawLine(Color(0xFFFFF3B0), Offset(w * 0.18f, h * 0.74f), Offset(w * 0.82f, h * 0.74f), strokeWidth = 4f, cap = StrokeCap.Round)
                }
                11 -> {
                    // Lishu cyber dragon circuit armor
                    drawLine(Color(0xFFFFD54F), Offset(w * 0.18f, h * 0.30f), Offset(w * 0.52f, h * 0.30f), strokeWidth = 3.5f, cap = StrokeCap.Round)
                    drawLine(Color(0xFFFFD54F), Offset(w * 0.52f, h * 0.30f), Offset(w * 0.68f, h * 0.55f), strokeWidth = 3.5f, cap = StrokeCap.Round)
                    drawLine(secondary, Offset(w * 0.22f, h * 0.72f), Offset(w * 0.82f, h * 0.72f), strokeWidth = 4.5f, cap = StrokeCap.Round)
                    drawCircle(Color(0xFFFFD54F), radius = 4.5f, center = Offset(w * 0.76f, h * 0.34f))
                }
                12 -> {
                    // Zaman emerald dragon spikes & gold armor trim
                    val spikes = Path().apply {
                        moveTo(w * 0.16f, h * 0.68f)
                        lineTo(w * 0.34f, h * 0.24f)
                        lineTo(w * 0.50f, h * 0.58f)
                        lineTo(w * 0.66f, h * 0.22f)
                        lineTo(w * 0.84f, h * 0.68f)
                    }
                    drawPath(spikes, color = Color(0xFFFFD166), style = Stroke(width = 4.2f, cap = StrokeCap.Round))
                    drawLine(secondary, Offset(w * 0.20f, h * 0.78f), Offset(w * 0.80f, h * 0.78f), strokeWidth = 4f, cap = StrokeCap.Round)
                }
                else -> {
                    val d = Path().apply {
                        moveTo(w * 0.50f, h * 0.22f)
                        lineTo(w * 0.74f, h * 0.50f)
                        lineTo(w * 0.50f, h * 0.78f)
                        lineTo(w * 0.26f, h * 0.50f)
                        close()
                    }
                    drawPath(d, color = secondary, style = Stroke(width = 3.5f))
                }
            }
        }
    }
}

