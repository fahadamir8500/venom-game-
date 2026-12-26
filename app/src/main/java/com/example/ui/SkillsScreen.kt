package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.SkillCatalog
import com.example.model.SkillType
import com.example.model.UserProfile
import com.example.render.ArenaGLRenderer
import com.example.render.ArenaGLView
import java.util.Locale

internal fun skillIcon(skill: SkillType): ImageVector = when (skill) {
    SkillType.MAGNET -> Icons.Filled.Sensors
    SkillType.GHOST -> Icons.Filled.VisibilityOff
    SkillType.SHIELD -> Icons.Filled.Shield
    SkillType.FAT -> Icons.Filled.ZoomOutMap
    SkillType.SPEED -> Icons.Filled.Bolt
    SkillType.HEALING -> Icons.Filled.Healing
    SkillType.SCORE_5X -> Icons.Filled.AutoAwesome
    SkillType.MYSTERY -> Icons.AutoMirrored.Filled.Help
}

@Composable
fun SkillsScreen(
    renderer: ArenaGLRenderer,
    profile: UserProfile?,
    skillLevels: Map<SkillType, Int>,
    onPreviewSkill: (SkillType) -> Unit,
    onUpgradeSkill: (SkillType) -> Unit,
    onResetPreview: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }

    var selectedSkill by remember { mutableStateOf(SkillType.MAGNET) }
    val coins = profile?.totalCoins ?: 0L

    LaunchedEffect(selectedSkill) {
        onPreviewSkill(selectedSkill)
    }

    DisposableEffect(Unit) {
        onDispose {
            onResetPreview()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
    ) {
        // Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("skills_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Column(modifier = Modifier.padding(start = 4.dp)) {
                    Text(
                        text = "COMBAT SKILLS",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Player-Only Active Abilities • Upgrade Lv.1–5",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GoldCoinEmblem(modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "$coins",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
        }

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val isWideLayout = maxWidth > maxHeight || maxWidth >= 560.dp

            val previewStage: @Composable (Modifier) -> Unit = { previewMod ->
                val accent = Color(selectedSkill.accentHex)
                val curLevel = (skillLevels[selectedSkill] ?: 0).coerceIn(0, SkillCatalog.MAX_LEVEL)
                val curStats = SkillCatalog.statsFor(selectedSkill, curLevel.coerceAtLeast(1))
                val nextStats = if (curLevel in 1 until SkillCatalog.MAX_LEVEL) {
                    SkillCatalog.statsFor(selectedSkill, curLevel + 1)
                } else {
                    null
                }
                val upgradeCost = SkillCatalog.upgradeCostCoins(selectedSkill, curLevel)

                Column(
                    modifier = previewMod,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.large)
                            .border(1.5.dp, accent.copy(alpha = 0.55f), MaterialTheme.shapes.large),
                    ) {
                        ArenaGLView(
                            renderer = renderer,
                            modifier = Modifier.fillMaxSize(),
                            enableTouchOrbit = true,
                        )
                        // Active skill preview tag
                        Surface(
                            modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                            color = Color(0xB8070B14),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.7f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = skillIcon(selectedSkill),
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "${selectedSkill.displayName.uppercase()} • ${if (curLevel == 0) "PREVIEW" else "LV.$curLevel"}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = accent,
                                    maxLines = 1,
                                )
                            }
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
                                Icon(
                                    Icons.Filled.TouchApp,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Drag to inspect 3D ability aura",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    // Selected Skill Stat Summary & Quick Action Bar
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF101829),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                SkillStatPill(
                                    label = "DURATION",
                                    value = if (nextStats != null) {
                                        "${formatSec(curStats.durationSec)} -> ${formatSec(nextStats.durationSec)}"
                                    } else {
                                        formatSec(curStats.durationSec)
                                    },
                                    accent = accent,
                                )
                                SkillStatPill(
                                    label = "COOLDOWN",
                                    value = if (nextStats != null) {
                                        "${formatSec(curStats.cooldownSec)} -> ${formatSec(nextStats.cooldownSec)}"
                                    } else {
                                        formatSec(curStats.cooldownSec)
                                    },
                                    accent = MaterialTheme.colorScheme.secondary,
                                )
                                SkillStatPill(
                                    label = curStats.powerMetricLabel.uppercase(),
                                    value = if (nextStats != null) {
                                        "${curStats.powerValueText} -> ${nextStats.powerValueText}"
                                    } else {
                                        curStats.powerValueText
                                    },
                                    accent = Color(0xFFFFC845),
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            if (upgradeCost == null) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = accent.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, accent),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("MAXED", style = MaterialTheme.typography.labelMedium, color = accent)
                                    }
                                }
                            } else {
                                val canAfford = coins >= upgradeCost
                                Button(
                                    onClick = { onUpgradeSkill(selectedSkill) },
                                    enabled = canAfford,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = accent,
                                        contentColor = Color(0xFF061018),
                                        disabledContainerColor = Color(0xFF1F2B44),
                                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("skill_preview_action_button"),
                                ) {
                                    if (canAfford) {
                                        GoldCoinEmblem(modifier = Modifier.size(15.dp))
                                    } else {
                                        Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(15.dp))
                                    }
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = if (curLevel == 0) "UNLOCK $upgradeCost" else "UPGRADE $upgradeCost",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val skillsListPane: @Composable (Modifier) -> Unit = { listMod ->
                LazyColumn(
                    modifier = listMod,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "mystery_skill_banner") {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFF1E1A0E),
                            border = BorderStroke(1.dp, Color(0xFFFFD54F).copy(alpha = 0.65f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFFFFD54F).copy(alpha = 0.18f))
                                        .border(1.dp, Color(0xFFFFD54F), RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = skillIcon(SkillType.MYSTERY),
                                        contentDescription = "Mystery skill pickup",
                                        tint = Color(0xFFFFD54F),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "MYSTERY PICKUP (?)",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = Color(0xFFFFD54F),
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = "Collect glowing ? orbs in the arena to roll any random skill into your inventory slot.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                    )
                                }
                            }
                        }
                    }
                    items(SkillCatalog.equippableSkills, key = { it.id }) { skill ->
                        val level = (skillLevels[skill] ?: 0).coerceIn(0, SkillCatalog.MAX_LEVEL)
                        val isSelected = selectedSkill == skill
                        val cost = SkillCatalog.upgradeCostCoins(skill, level)
                        val stats = SkillCatalog.statsFor(skill, level.coerceAtLeast(1))
                        val accent = Color(skill.accentHex)
                        val canAfford = cost != null && coins >= cost

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedSkill = skill }
                                .testTag("skill_card_${skill.id}"),
                            colors = CardDefaults.cardColors(
                                containerColor = when {
                                    isSelected -> Color(0xFF142138)
                                    level > 0 -> Color(0xFF10192A)
                                    else -> Color(0xFF0C121F)
                                },
                            ),
                            border = BorderStroke(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = when {
                                    isSelected -> accent
                                    level > 0 -> accent.copy(alpha = 0.45f)
                                    else -> Color(0xFF283856)
                                },
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(13.dp))
                                        .background(accent.copy(alpha = if (level > 0) 0.22f else 0.12f))
                                        .border(1.2.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(13.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = skillIcon(skill),
                                        contentDescription = skill.displayName,
                                        tint = accent,
                                        modifier = Modifier.size(25.dp),
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = skill.displayName,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (level > 0) accent.copy(alpha = 0.20f) else Color(0xFF1A2438),
                                        ) {
                                            Text(
                                                text = if (level == 0) "LOCKED" else if (level >= SkillCatalog.MAX_LEVEL) "MAX LV.5" else "LV.$level",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                ),
                                                color = if (level > 0) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = skill.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    // 5-pip level progress indicator + stats
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        for (lv in 1..SkillCatalog.MAX_LEVEL) {
                                            Box(
                                                modifier = Modifier
                                                    .width(16.dp)
                                                    .height(4.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (lv <= level) accent else Color(0xFF24314B)
                                                    ),
                                            )
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "${formatSec(stats.durationSec)} • CD ${formatSec(stats.cooldownSec)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                if (cost == null) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = accent.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(Icons.Filled.CheckCircle, contentDescription = "Max level", tint = accent, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("MAX", style = MaterialTheme.typography.labelSmall, color = accent)
                                        }
                                    }
                                } else {
                                    Surface(
                                        onClick = {
                                            selectedSkill = skill
                                            onUpgradeSkill(skill)
                                        },
                                        enabled = canAfford,
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (canAfford) accent.copy(alpha = 0.22f) else Color(0xFF0E1526),
                                        border = BorderStroke(
                                            1.25.dp,
                                            if (canAfford) accent else Color(0xFF2D3F61),
                                        ),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("skill_upgrade_${skill.id}"),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            if (canAfford) {
                                                GoldCoinEmblem(modifier = Modifier.size(15.dp))
                                            } else {
                                                Icon(
                                                    Icons.Filled.Lock,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(15.dp),
                                                )
                                            }
                                            Spacer(Modifier.width(5.dp))
                                            Column(horizontalAlignment = Alignment.Start) {
                                                Text(
                                                    text = if (level == 0) "UNLOCK" else "LV.${level + 1}",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold,
                                                    ),
                                                    color = if (canAfford) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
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
                }
            }

            if (isWideLayout) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    previewStage(Modifier.weight(0.45f).fillMaxHeight())
                    skillsListPane(Modifier.weight(0.55f).fillMaxHeight())
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    previewStage(Modifier.fillMaxWidth().height(210.dp))
                    skillsListPane(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun SkillStatPill(
    label: String,
    value: String,
    accent: Color,
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = accent,
            maxLines = 1,
        )
    }
}

private fun formatSec(sec: Float): String =
    String.format(Locale.US, "%.1fs", sec).replace(".0s", "s")
