package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.TouchApp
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.CosmeticCatalog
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
    onBack: () -> Unit,
    initialTab: Int = 0,
) {
    BackHandler { onBack() }

    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 3)) }
    val tabs = listOf("Skins", "Eyes", "Headwear", "Trails")
    val coins = profile?.totalCoins ?: 0L

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(48.dp).testTag("shop_back_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text("VENOM CUSTOMIZATION", style = MaterialTheme.typography.titleLarge)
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
                    Icon(Icons.Filled.MonetizationOn, contentDescription = "Coins", tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("$coins", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
                }
            }
        }

        // Interactive 3D Rotatable Preview
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(235.dp)
                .padding(horizontal = 16.dp)
                .clip(MaterialTheme.shapes.large),
        ) {
            ArenaGLView(
                renderer = renderer,
                modifier = Modifier.fillMaxSize(),
                enableTouchOrbit = true,
            )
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

        Spacer(Modifier.height(10.dp))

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
                    text = { Text(title, style = MaterialTheme.typography.labelLarge) },
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (selectedTab) {
                0 -> items(CosmeticCatalog.skins) { skin ->
                    val unlocked = profile?.unlockedSkins?.contains(skin.id) == true
                    val equipped = profile?.equippedSkin == skin.id
                    CosmeticItemCard(
                        title = skin.name,
                        subtitle = "${skin.category} • ${if (skin.metallic > 0.7f) "Metallic Finish" else if (skin.emissive > 0.4f) "Glow Finish" else "Scaled Finish"}",
                        swatch = Color(skin.primaryRgb[0], skin.primaryRgb[1], skin.primaryRgb[2]),
                        accentSwatch = Color(skin.secondaryRgb[0], skin.secondaryRgb[1], skin.secondaryRgb[2]),
                        cost = skin.costCoins,
                        unlocked = unlocked,
                        equipped = equipped,
                        canAfford = coins >= skin.costCoins,
                        tag = "shop_skin_${skin.id}",
                        onClick = { onSelectSkin(skin.id) },
                    )
                }
                1 -> items(CosmeticCatalog.eyes) { eye ->
                    val unlocked = profile?.unlockedEyes?.contains(eye.id) == true
                    val equipped = profile?.equippedEye == eye.id
                    CosmeticItemCard(
                        title = eye.name,
                        subtitle = if (eye.glowStrength > 0.5f) "Emissive Luminous Pupils" else "Natural Reptile Gaze",
                        swatch = Color(eye.irisRgb[0], eye.irisRgb[1], eye.irisRgb[2]),
                        accentSwatch = Color(eye.scleraRgb[0], eye.scleraRgb[1], eye.scleraRgb[2]),
                        cost = eye.costCoins,
                        unlocked = unlocked,
                        equipped = equipped,
                        canAfford = coins >= eye.costCoins,
                        tag = "shop_eye_${eye.id}",
                        onClick = { onSelectEye(eye.id) },
                    )
                }
                2 -> items(CosmeticCatalog.accessories) { acc ->
                    val unlocked = profile?.unlockedAccessories?.contains(acc.id) == true
                    val equipped = profile?.equippedAccessory == acc.id
                    CosmeticItemCard(
                        title = acc.name,
                        subtitle = if (acc.id == "none") "Clean aerodynamic head" else "3D Headgear Ornament",
                        swatch = Color(acc.rgb[0], acc.rgb[1], acc.rgb[2]),
                        accentSwatch = MaterialTheme.colorScheme.secondary,
                        cost = acc.costCoins,
                        unlocked = unlocked,
                        equipped = equipped,
                        canAfford = coins >= acc.costCoins,
                        tag = "shop_acc_${acc.id}",
                        onClick = { onSelectAccessory(acc.id) },
                    )
                }
                else -> items(CosmeticCatalog.trails) { trail ->
                    val unlocked = profile?.unlockedTrails?.contains(trail.id) == true
                    val equipped = profile?.equippedTrail == trail.id
                    CosmeticItemCard(
                        title = trail.name,
                        subtitle = "Boost energy particle & glow trail",
                        swatch = Color(trail.rgb[0], trail.rgb[1], trail.rgb[2]),
                        accentSwatch = MaterialTheme.colorScheme.primary,
                        cost = trail.costCoins,
                        unlocked = unlocked,
                        equipped = equipped,
                        canAfford = coins >= trail.costCoins,
                        tag = "shop_trail_${trail.id}",
                        onClick = { onSelectTrail(trail.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CosmeticItemCard(
    title: String,
    subtitle: String,
    swatch: Color,
    accentSwatch: Color,
    cost: Int,
    unlocked: Boolean,
    equipped: Boolean,
    canAfford: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(tag),
        colors = CardDefaults.cardColors(
            containerColor = if (equipped) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.surfaceVariant,
        ),
        border = BorderStroke(
            width = if (equipped) 2.dp else 1.dp,
            color = if (equipped) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(swatch),
                contentAlignment = Alignment.BottomEnd,
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(accentSwatch)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when {
                equipped -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = "Equipped", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("EQUIPPED", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
                unlocked -> {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            "EQUIP",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
                else -> {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (canAfford) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surface,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (canAfford) Icons.Filled.MonetizationOn else Icons.Filled.Lock,
                                contentDescription = null,
                                tint = if (canAfford) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "$cost",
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
