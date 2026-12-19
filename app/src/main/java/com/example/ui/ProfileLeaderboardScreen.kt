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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.AvatarCatalog
import com.example.model.CosmeticCatalog
import com.example.model.LeaderboardEntry
import com.example.model.UiState
import com.example.model.UserProfile

@Composable
fun ProfileLeaderboardScreen(
    currentUserId: String,
    isSignedInOnline: Boolean,
    profile: UserProfile?,
    localLeaderboardState: UiState<List<LeaderboardEntry>>,
    globalLeaderboardState: UiState<List<LeaderboardEntry>>,
    onUpdateName: (String) -> Unit,
    onSelectAvatar: (String) -> Unit = {},
    onSignInOnline: () -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }

    var editingName by remember { mutableStateOf(false) }
    var nameDraft by remember(profile?.displayName) { mutableStateOf(profile?.displayName ?: "") }
    var leaderboardTab by remember { mutableIntStateOf(0) } // 0 = Local Hall of Fame, 1 = Global

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.widthIn(max = 980.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(48.dp).testTag("profile_back_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text(
                    text = "PROFILE & HALL OF FAME",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isSignedInOnline) {
                OutlinedButton(
                    onClick = onSignOut,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.height(48.dp).testTag("sign_out_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.sign_out), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }

        val profileCard: @Composable () -> Unit = {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        if (editingName) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = nameDraft,
                                    onValueChange = { nameDraft = it.take(28) },
                                    singleLine = true,
                                    label = { Text("Display Name") },
                                    modifier = Modifier.weight(1f),
                                )
                                Button(
                                    onClick = {
                                        val cleaned = nameDraft.trim()
                                        onUpdateName(cleaned)
                                        if (cleaned.length >= 2) {
                                            editingName = false
                                        }
                                    },
                                    modifier = Modifier.height(48.dp).testTag("profile_save_name_button"),
                                ) {
                                    Text("Save")
                                }
                            }
                        } else {
                            PlayerAvatarImage(
                                avatarId = profile?.equippedAvatar ?: "viper",
                                size = 54.dp,
                                borderColor = MaterialTheme.colorScheme.primary,
                                borderWidth = 2.dp,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile?.displayName ?: "ViperPlayer",
                                    style = MaterialTheme.typography.headlineMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "Equipped: ${CosmeticCatalog.skinById(profile?.equippedSkin ?: "").name} • ${if (isSignedInOnline) "Cloud Synced" else "Offline Profile"}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = { editingName = true },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(Icons.Filled.Edit, contentDescription = "Edit display name")
                            }
                        }
                    }

                    // Selectable DP Avatar Picker
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "PROFILE AVATAR (DP)",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(AvatarCatalog.avatars, key = { it.id }) { option ->
                                val selected = (profile?.equippedAvatar ?: "viper") == option.id
                                val accent = Color(option.accentHex)
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onSelectAvatar(option.id) }
                                        .background(if (selected) accent.copy(alpha = 0.16f) else Color.Transparent)
                                        .border(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) accent else Color(0xFF283856),
                                            shape = RoundedCornerShape(12.dp),
                                        )
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                        .testTag("avatar_option_${option.id}"),
                                ) {
                                    PlayerAvatarImage(
                                        avatarId = option.id,
                                        size = 44.dp,
                                        borderColor = if (selected) accent else Color(0xFF334155),
                                        borderWidth = if (selected) 2.dp else 1.dp,
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = option.label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatBox("Games", "${profile?.totalGames ?: 0}", Modifier.weight(1f))
                        StatBox("Best Score", "${profile?.bestScore ?: 0}", Modifier.weight(1f))
                        StatBox("Max Len", "${profile?.highestLength ?: 10}", Modifier.weight(1f))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatBox("Coins", "${profile?.totalCoins ?: 0}", Modifier.weight(1f))
                        StatBox("Victories", "${profile?.totalVictories ?: 0}", Modifier.weight(1f))
                        StatBox("Skins", "${profile?.unlockedSkins?.size ?: 1}/${CosmeticCatalog.skins.size}", Modifier.weight(1f))
                    }

                    if (!isSignedInOnline) {
                        OutlinedButton(
                            onClick = onSignInOnline,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("profile_google_signin_button"),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("LINK GOOGLE ACCOUNT (OPTIONAL CLOUD BACKUP)", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        val hallHeader: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("ARENA HALL OF FAME", style = MaterialTheme.typography.titleMedium)
                }
                TabRow(selectedTabIndex = leaderboardTab) {
                    Tab(
                        selected = leaderboardTab == 0,
                        onClick = { leaderboardTab = 0 },
                        text = { Text("Offline Ranks") },
                    )
                    Tab(
                        selected = leaderboardTab == 1,
                        onClick = { leaderboardTab = 1 },
                        text = { Text("Global Cloud") },
                    )
                }
            }
        }

        val shownState = if (leaderboardTab == 0) localLeaderboardState else globalLeaderboardState

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            val isLandscape = maxWidth > maxHeight && maxWidth >= 560.dp

            if (isLandscape) {
                Row(
                    modifier = Modifier.widthIn(max = 980.dp).fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(0.46f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        profileCard()
                    }
                    Column(
                        modifier = Modifier.weight(0.54f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        hallHeader()
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (leaderboardTab == 1 && !isSignedInOnline) {
                                item {
                                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(18.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text("Sign in with Google when online to view Global Cloud ranks.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            } else {
                                when (shownState) {
                                    is UiState.Loading -> item {
                                        Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                            CircularProgressIndicator()
                                        }
                                    }
                                    is UiState.Error -> item {
                                        Text(shownState.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                                    }
                                    is UiState.Success -> {
                                        val entries = shownState.data
                                        if (entries.isEmpty()) {
                                            item {
                                                Text("Play a match to set your Hall of Fame score!", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        } else {
                                            itemsIndexed(entries) { idx, entry ->
                                                val isSelf = entry.userId == currentUserId || entry.id == "local_self"
                                                LeaderboardRowCard(idx = idx, entry = entry, isSelf = isSelf)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item { profileCard() }
                    item { hallHeader() }
                    if (leaderboardTab == 1 && !isSignedInOnline) {
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text("Sign in with Google when online to view Global Cloud ranks.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    } else {
                        when (shownState) {
                            is UiState.Loading -> item {
                                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator()
                                }
                            }
                            is UiState.Error -> item {
                                Text(shownState.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                            }
                            is UiState.Success -> {
                                val entries = shownState.data
                                if (entries.isEmpty()) {
                                    item {
                                        Text("Play a match to set your Hall of Fame score!", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                } else {
                                    itemsIndexed(entries) { idx, entry ->
                                        val isSelf = entry.userId == currentUserId || entry.id == "local_self"
                                        LeaderboardRowCard(idx = idx, entry = entry, isSelf = isSelf)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LeaderboardRowCard(
    idx: Int,
    entry: LeaderboardEntry,
    isSelf: Boolean,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isSelf) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(
            1.dp,
            if (isSelf) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                if (idx == 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.width(44.dp),
                    ) {
                        BossCrownIcon(modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "#1",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                } else {
                    Text(
                        text = "#${idx + 1}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.width(44.dp),
                    )
                }
                PlayerAvatarImage(
                    avatarId = entry.equippedAvatar,
                    size = 34.dp,
                    borderColor = if (isSelf) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    borderWidth = 1.2.dp,
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Max Len ${entry.highestLength} • ${entry.totalVictories} Wins",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text("${entry.bestScore}", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun StatBox(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
