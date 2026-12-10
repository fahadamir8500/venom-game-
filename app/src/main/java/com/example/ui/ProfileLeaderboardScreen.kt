package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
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
            modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(48.dp).testTag("profile_back_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text("PROFILE & HALL OF FAME", style = MaterialTheme.typography.titleLarge)
            }
            if (isSignedInOnline) {
                OutlinedButton(
                    onClick = onSignOut,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("sign_out_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.sign_out), style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                                            if (nameDraft.trim().length >= 2) {
                                                onUpdateName(nameDraft.trim())
                                                editingName = false
                                            }
                                        },
                                    ) {
                                        Text("Save")
                                    }
                                }
                            } else {
                                Column {
                                    Text(profile?.displayName ?: "ViperPlayer", style = MaterialTheme.typography.headlineMedium)
                                    Text(
                                        "Equipped: ${CosmeticCatalog.skinById(profile?.equippedSkin ?: "").name} • ${if (isSignedInOnline) "Cloud Synced" else "Offline Profile"}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                }
                                IconButton(onClick = { editingName = true }) {
                                    Icon(Icons.Filled.Edit, contentDescription = "Edit display name")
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
                                modifier = Modifier.fillMaxWidth().height(46.dp).testTag("profile_google_signin_button"),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("LINK GOOGLE ACCOUNT (OPTIONAL CLOUD BACKUP)", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }

            item {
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
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "#${idx + 1}",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = if (idx == 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.width(38.dp),
                                            )
                                            Column {
                                                Text(entry.displayName, style = MaterialTheme.typography.titleMedium)
                                                Text("Max Len ${entry.highestLength} • ${entry.totalVictories} Wins", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        Text("${entry.bestScore}", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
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
