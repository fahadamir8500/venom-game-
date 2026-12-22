package com.example.ui

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BluetoothLobbyState
import com.example.data.BtDeviceItem
import com.example.model.ArenaTheme
import com.example.model.MultiplayerRoom
import com.example.model.RoomPlayer
import com.example.model.UiState

@Composable
fun MultiplayerScreen(
    onlineUserId: String?,
    pendingInviteCode: String? = null,
    onConsumeInviteCode: () -> Unit = {},
    btLobby: BluetoothLobbyState,
    btPairedDevices: List<BtDeviceItem>,
    btDiscoveredDevices: List<BtDeviceItem>,
    btScanning: Boolean,
    btConnecting: Boolean,
    btSupported: Boolean,
    btEnabled: Boolean,
    btHasPermissions: Boolean,
    btRequiredPermissions: Array<String>,
    onRefreshBtDevices: () -> Unit,
    onStartBtScan: () -> Unit,
    onHostBtArena: () -> Unit,
    onJoinBtDevice: (String) -> Unit,
    onUpdateBtArena: (ArenaTheme, Boolean, Boolean) -> Unit,
    onToggleBtReady: (Boolean) -> Unit,
    onStartBtMatch: () -> Unit,
    onLeaveBtSession: () -> Unit,
    activeRoom: MultiplayerRoom?,
    roomPlayers: List<RoomPlayer>,
    publicRoomsState: UiState<List<MultiplayerRoom>>,
    countdownSeconds: Int?,
    busy: Boolean,
    onSignInOnline: () -> Unit,
    onQuickMatch: () -> Unit,
    onCreatePrivateRoom: () -> Unit,
    onJoinRoomCode: (String) -> Unit,
    onToggleReady: (Boolean) -> Unit,
    onChangeRoomArena: (ArenaTheme) -> Unit,
    onChangeRoomEndless: (Boolean) -> Unit = {},
    onStartMatch: () -> Unit,
    onLeaveRoom: () -> Unit,
    onBack: () -> Unit,
    onStatusMessage: (String) -> Unit = {},
) {
    BackHandler {
        when {
            btLobby.active -> onLeaveBtSession()
            activeRoom != null -> onLeaveRoom()
            else -> onBack()
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Bluetooth (Offline), 1 = Online Cloud
    var joinCodeInput by remember { mutableStateOf("") }
    var permissionGrantedState by remember(btHasPermissions) { mutableStateOf(btHasPermissions) }
    var btEnabledState by remember(btEnabled) { mutableStateOf(btEnabled) }
    var pendingBtAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    LaunchedEffect(pendingInviteCode) {
        if (!pendingInviteCode.isNullOrBlank()) {
            selectedTab = 1
            joinCodeInput = pendingInviteCode
            onConsumeInviteCode()
        }
    }

    val btEnableLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val enabledNow = result.resultCode == Activity.RESULT_OK
        btEnabledState = enabledNow
        onRefreshBtDevices()
        if (enabledNow) {
            pendingBtAction?.invoke()
        } else {
            onStatusMessage("Bluetooth must be turned on to host or join nearby arenas")
        }
        pendingBtAction = null
    }

    val btDiscoverableLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results.isNotEmpty() && results.values.all { it }
        permissionGrantedState = granted
        if (granted) {
            onRefreshBtDevices()
            pendingBtAction?.invoke()
        } else {
            onStatusMessage("Bluetooth permissions are required for nearby multiplayer")
        }
        pendingBtAction = null
    }

    fun launchBluetoothEnable() {
        runCatching {
            btEnableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        }.onFailure {
            pendingBtAction = null
            onStatusMessage("Bluetooth settings are unavailable on this device")
        }
    }

    fun launchBluetoothDiscoverable() {
        runCatching {
            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
            }
            btDiscoverableLauncher.launch(intent)
        }.onFailure {
            onStatusMessage("Bluetooth discoverable mode is unavailable on this device")
        }
    }

    fun runWithBluetoothReady(action: () -> Unit) {
        if (!permissionGrantedState) {
            pendingBtAction = action
            runCatching {
                permissionLauncher.launch(btRequiredPermissions)
            }.onFailure {
                pendingBtAction = null
                onStatusMessage("Unable to open Bluetooth permission prompt")
            }
            return
        }
        if (!btEnabledState) {
            pendingBtAction = action
            launchBluetoothEnable()
            return
        }
        action()
    }

    val activeCountdown = btLobby.countdownSec ?: countdownSeconds

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.widthIn(max = 980.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = {
                        when {
                            btLobby.active -> onLeaveBtSession()
                            activeRoom != null -> onLeaveRoom()
                            else -> onBack()
                        }
                    },
                    modifier = Modifier.size(48.dp).testTag("mp_back_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text(
                    text = "MULTIPLAYER ARENA",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!btLobby.active && activeRoom == null) {
                Spacer(Modifier.height(4.dp))
                TabRow(
                    selectedTabIndex = selectedTab,
                    modifier = Modifier.widthIn(max = 980.dp).fillMaxWidth(),
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        modifier = Modifier.testTag("mp_tab_bluetooth"),
                        text = { Text("Bluetooth (Offline)") },
                        icon = { Icon(Icons.Filled.Bluetooth, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        modifier = Modifier.testTag("mp_tab_online"),
                        text = { Text("Online Cloud") },
                        icon = { Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            when {
                btLobby.active -> {
                    BluetoothLobbyContent(
                        btLobby = btLobby,
                        onMakeDiscoverable = { launchBluetoothDiscoverable() },
                        onUpdateArena = onUpdateBtArena,
                        onToggleReady = onToggleBtReady,
                        onStartMatch = onStartBtMatch,
                        onLeave = onLeaveBtSession,
                    )
                }

                activeRoom != null && onlineUserId != null -> {
                    OnlineRoomLobbyContent(
                        currentUserId = onlineUserId,
                        activeRoom = activeRoom,
                        roomPlayers = roomPlayers,
                        onToggleReady = onToggleReady,
                        onChangeRoomArena = onChangeRoomArena,
                        onChangeRoomEndless = onChangeRoomEndless,
                        onStartMatch = onStartMatch,
                        onLeaveRoom = onLeaveRoom,
                        onStatusMessage = onStatusMessage,
                    )
                }

                selectedTab == 0 -> {
                    BluetoothSetupContent(
                        btSupported = btSupported,
                        permissionGranted = permissionGrantedState,
                        btEnabled = btEnabledState,
                        scanning = btScanning,
                        connecting = btConnecting,
                        pairedDevices = btPairedDevices,
                        discoveredDevices = btDiscoveredDevices,
                        onRequestPermissions = {
                            runCatching { permissionLauncher.launch(btRequiredPermissions) }.onFailure {
                                onStatusMessage("Unable to open Bluetooth permission prompt")
                            }
                        },
                        onEnableBluetooth = { launchBluetoothEnable() },
                        onMakeDiscoverable = {
                            runWithBluetoothReady { launchBluetoothDiscoverable() }
                        },
                        onHostArena = { runWithBluetoothReady(onHostBtArena) },
                        onScanDevices = { runWithBluetoothReady(onStartBtScan) },
                        onJoinDevice = { addr -> runWithBluetoothReady { onJoinBtDevice(addr) } },
                    )
                }

                else -> {
                    OnlineLobbyBrowserContent(
                        isSignedIn = onlineUserId != null,
                        publicRoomsState = publicRoomsState,
                        busy = busy,
                        joinCodeInput = joinCodeInput,
                        onJoinCodeChange = { joinCodeInput = it },
                        onSignInOnline = onSignInOnline,
                        onQuickMatch = onQuickMatch,
                        onCreatePrivateRoom = onCreatePrivateRoom,
                        onJoinRoomCode = onJoinRoomCode,
                    )
                }
            }
        }

        if (activeCountdown != null) {
            val countdownBackdrop = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xCC070B14))
                    .clickable(interactionSource = countdownBackdrop, indication = null) {},
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("MATCH STARTING", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "$activeCountdown",
                        style = MaterialTheme.typography.displayLarge,
                        color = MaterialTheme.colorScheme.tertiary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun BluetoothSetupContent(
    btSupported: Boolean,
    permissionGranted: Boolean,
    btEnabled: Boolean,
    scanning: Boolean,
    connecting: Boolean,
    pairedDevices: List<BtDeviceItem>,
    discoveredDevices: List<BtDeviceItem>,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onMakeDiscoverable: () -> Unit,
    onHostArena: () -> Unit,
    onScanDevices: () -> Unit,
    onJoinDevice: (String) -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.widthIn(max = 980.dp).fillMaxSize()) {
        val isLandscape = maxWidth > maxHeight && maxWidth >= 560.dp

        @Composable
        fun SetupControlsPane() {
            if (!btSupported) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(
                        "Bluetooth hardware was not detected on this device.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Offline Bluetooth Battle Royale", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Play 100% offline with nearby friends! Real opponents show a bold Red Outline. If eliminated, tap Respawn to start fresh at 0 score & starting size.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (!permissionGranted || !btEnabled) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!permissionGranted) {
                                Button(
                                    onClick = onRequestPermissions,
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("bt_grant_permission_button"),
                                ) {
                                    Text("ALLOW BLUETOOTH", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (!btEnabled) {
                                OutlinedButton(
                                    onClick = onEnableBluetooth,
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("bt_enable_button"),
                                ) {
                                    Text("TURN ON BT", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onHostArena,
                            enabled = btSupported && !connecting,
                            modifier = Modifier.weight(1f).height(50.dp).testTag("bt_host_button"),
                        ) {
                            Icon(Icons.Filled.Bluetooth, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("HOST ARENA", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onScanDevices,
                            enabled = btSupported && !scanning && !connecting,
                            modifier = Modifier.weight(1f).height(50.dp).testTag("bt_scan_button"),
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.tertiary),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.tertiary),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.BluetoothSearching, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (scanning) "SCANNING..." else "SCAN NEARBY", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    OutlinedButton(
                        onClick = onMakeDiscoverable,
                        enabled = btSupported,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("bt_discoverable_button"),
                    ) {
                        Icon(Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("MAKE THIS PHONE DISCOVERABLE (5 MIN)", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    if (connecting || scanning) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(
                                if (connecting) "Connecting to Bluetooth host..." else "Scanning for nearby Bluetooth players...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }
                }
            }
        }

        if (isLandscape) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.47f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SetupControlsPane()
                }
                LazyColumn(
                    modifier = Modifier.weight(0.53f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    if (discoveredDevices.isNotEmpty()) {
                        item {
                            Text("DISCOVERED NEARBY DEVICES", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                        }
                        items(discoveredDevices, key = { "disc_${it.address}" }) { dev ->
                            BluetoothDeviceCard(dev = dev, onConnect = { onJoinDevice(dev.address) })
                        }
                    }
                    item {
                        Text("PAIRED BLUETOOTH DEVICES", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (pairedDevices.isEmpty()) {
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Text(
                                    text = if (permissionGranted) "No paired devices yet. Tap Scan Nearby or pair via Android Bluetooth settings."
                                    else "Grant Nearby Devices permission to view paired friends.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                    } else {
                        items(pairedDevices, key = { "pair_${it.address}" }) { dev ->
                            BluetoothDeviceCard(dev = dev, onConnect = { onJoinDevice(dev.address) })
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SetupControlsPane()
                    }
                }
                if (discoveredDevices.isNotEmpty()) {
                    item {
                        Text("DISCOVERED NEARBY DEVICES", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                    }
                    items(discoveredDevices, key = { "disc_${it.address}" }) { dev ->
                        BluetoothDeviceCard(dev = dev, onConnect = { onJoinDevice(dev.address) })
                    }
                }
                item {
                    Text("PAIRED BLUETOOTH DEVICES", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (pairedDevices.isEmpty()) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Text(
                                text = if (permissionGranted) "No paired devices yet. Tap Scan Nearby or pair via Android Bluetooth settings."
                                else "Grant Nearby Devices permission to view paired friends.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                } else {
                    items(pairedDevices, key = { "pair_${it.address}" }) { dev ->
                        BluetoothDeviceCard(dev = dev, onConnect = { onJoinDevice(dev.address) })
                    }
                }
            }
        }
    }
}

@Composable
private fun BluetoothDeviceCard(dev: BtDeviceItem, onConnect: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onConnect),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Bluetooth, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(dev.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${dev.address} • ${if (dev.paired) "Paired" else "Nearby"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text("CONNECT", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun BluetoothLobbyContent(
    btLobby: BluetoothLobbyState,
    onMakeDiscoverable: () -> Unit,
    onUpdateArena: (ArenaTheme, Boolean, Boolean) -> Unit,
    onToggleReady: (Boolean) -> Unit,
    onStartMatch: () -> Unit,
    onLeave: () -> Unit,
) {
    val currentArena = ArenaTheme.fromId(btLobby.arenaId)
    BoxWithConstraints(modifier = Modifier.widthIn(max = 980.dp).fillMaxSize()) {
        val isLandscape = maxWidth > maxHeight && maxWidth >= 560.dp

        @Composable
        fun LobbyInfoCard() {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("BLUETOOTH LOBBY", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            Text(
                                text = btLobby.roomLabel,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
                            Text(
                                text = "${btLobby.players.size} CONNECTED",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Arena: ${currentArena.displayName}", style = MaterialTheme.typography.bodyMedium)
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (btLobby.endlessMode) Color(0x2800E5A3) else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                if (btLobby.endlessMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            ),
                        ) {
                            Text(
                                text = if (btLobby.endlessMode) "ENDLESS • NO TIME LIMIT" else "TIMED MATCH",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (btLobby.endlessMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }

                    if (btLobby.isHost) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(ArenaTheme.entries, key = { it.id }) { arena ->
                                val selected = arena == currentArena
                                Surface(
                                    onClick = { onUpdateArena(arena, btLobby.fillWithBots, btLobby.endlessMode) },
                                    shape = MaterialTheme.shapes.small,
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        StageEmblemIcon(
                                            theme = arena,
                                            accent = Color(arena.accentHex),
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Text(arena.displayName, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Fill Arena with AI Bots", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = btLobby.fillWithBots,
                                onCheckedChange = { onUpdateArena(currentArena, it, btLobby.endlessMode) },
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Endless Mode (No Time Limit)", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "Includes existing AI snakes & respawn at 0 score",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = btLobby.endlessMode,
                                onCheckedChange = { onUpdateArena(currentArena, btLobby.fillWithBots, it) },
                                modifier = Modifier.testTag("bt_endless_mode_switch"),
                            )
                        }
                        OutlinedButton(
                            onClick = onMakeDiscoverable,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            Icon(Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("MAKE DISCOVERABLE FOR FRIENDS", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        @Composable
        fun LobbyActionsRow() {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onLeave,
                    modifier = Modifier.height(50.dp).testTag("bt_leave_button"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Leave Bluetooth session")
                    Spacer(Modifier.width(6.dp))
                    Text("LEAVE")
                }

                if (btLobby.isHost) {
                    Button(
                        onClick = onStartMatch,
                        modifier = Modifier.weight(1f).height(50.dp).testTag("bt_start_match_button"),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("START MATCH", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    var guestReady by remember(btLobby.hostId, btLobby.active, btLobby.status) { mutableStateOf(true) }
                    Button(
                        onClick = {
                            guestReady = !guestReady
                            onToggleReady(guestReady)
                        },
                        modifier = Modifier.weight(1f).height(50.dp).testTag("bt_ready_button"),
                    ) {
                        Text(
                            text = if (guestReady) "READY ✓ (WAIT)" else "MARK READY",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (isLandscape) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.48f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LobbyInfoCard()
                }
                Column(
                    modifier = Modifier.weight(0.52f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("BLUETOOTH PLAYERS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(btLobby.players, key = { it.userId }) { player ->
                            BluetoothLobbyPlayerCard(player = player, isHost = player.userId == btLobby.hostId)
                        }
                    }
                    LobbyActionsRow()
                }
            }
        } else {
            Column(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LobbyInfoCard()
                Text("BLUETOOTH PLAYERS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(btLobby.players, key = { it.userId }) { player ->
                        BluetoothLobbyPlayerCard(player = player, isHost = player.userId == btLobby.hostId)
                    }
                }
                LobbyActionsRow()
            }
        }
    }
}

@Composable
private fun BluetoothLobbyPlayerCard(player: RoomPlayer, isHost: Boolean) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PlayerAvatarImage(
                avatarId = player.avatarId,
                size = 38.dp,
                borderColor = if (isHost) MaterialTheme.colorScheme.tertiary else Color(0xFFFF3A52),
                borderWidth = 1.6.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = player.displayName + if (isHost) " (Host)" else "",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Skin: ${player.skinId}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = if (player.ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (player.ready) "READY" else "WAITING",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (player.ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun OnlineLobbyBrowserContent(
    isSignedIn: Boolean,
    publicRoomsState: UiState<List<MultiplayerRoom>>,
    busy: Boolean,
    joinCodeInput: String,
    onJoinCodeChange: (String) -> Unit,
    onSignInOnline: () -> Unit,
    onQuickMatch: () -> Unit,
    onCreatePrivateRoom: () -> Unit,
    onJoinRoomCode: (String) -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.widthIn(max = 980.dp).fillMaxSize()) {
        val isLandscape = maxWidth > maxHeight && maxWidth >= 560.dp

        if (!isSignedIn) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.Center,
            ) {
                Card(
                    modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Filled.Public, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(38.dp))
                        Text("Optional Internet Multiplayer", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Offline Solo & Bluetooth Multiplayer work without an account. Sign in with Google when online to access global cloud rooms.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Button(
                            onClick = onSignInOnline,
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("mp_online_signin_button"),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("SIGN IN WITH GOOGLE", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            return@BoxWithConstraints
        }

        @Composable
        fun OnlineActionsPane() {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("20-Snake Online Battle Royale", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Compete against online rivals + AI bots until the last serpent survives.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onQuickMatch,
                            enabled = !busy,
                            modifier = Modifier.weight(1f).height(50.dp).testTag("mp_quick_match_button"),
                        ) {
                            Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("QUICK MATCH", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onCreatePrivateRoom,
                            enabled = !busy,
                            modifier = Modifier.weight(1f).height(50.dp).testTag("mp_create_private_button"),
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.tertiary),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.tertiary),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("PRIVATE ROOM", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Join by Room Code", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = joinCodeInput,
                            onValueChange = { onJoinCodeChange(it.uppercase().take(12)) },
                            label = { Text("Enter Code (e.g. A7K9M2)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("mp_join_code_input"),
                        )
                        Button(
                            onClick = { onJoinRoomCode(joinCodeInput) },
                            enabled = !busy && joinCodeInput.trim().length >= 4,
                            modifier = Modifier.height(52.dp).testTag("mp_join_code_button"),
                        ) {
                            Text("JOIN", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        if (isLandscape) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.47f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OnlineActionsPane()
                }
                LazyColumn(
                    modifier = Modifier.weight(0.53f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    item {
                        Text("OPEN PUBLIC ROOMS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    when (publicRoomsState) {
                        is UiState.Loading -> item {
                            Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                        is UiState.Error -> item {
                            Text(publicRoomsState.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                        }
                        is UiState.Success -> {
                            val rooms = publicRoomsState.data
                            if (rooms.isEmpty()) {
                                item {
                                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(20.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Icon(Icons.Filled.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(34.dp))
                                            Spacer(Modifier.height(6.dp))
                                            Text("No open public rooms right now", style = MaterialTheme.typography.titleMedium)
                                            Text("Tap Quick Match to open a new public arena lobby.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            } else {
                                items(rooms, key = { it.roomCode }) { room ->
                                    PublicRoomCard(room = room, onJoin = { onJoinRoomCode(room.roomCode) })
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        OnlineActionsPane()
                    }
                }
                item {
                    Text("OPEN PUBLIC ROOMS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                when (publicRoomsState) {
                    is UiState.Loading -> item {
                        Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    is UiState.Error -> item {
                        Text(publicRoomsState.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                    is UiState.Success -> {
                        val rooms = publicRoomsState.data
                        if (rooms.isEmpty()) {
                            item {
                                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Icon(Icons.Filled.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(34.dp))
                                        Spacer(Modifier.height(6.dp))
                                        Text("No open public rooms right now", style = MaterialTheme.typography.titleMedium)
                                        Text("Tap Quick Match to open a new public arena lobby.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        } else {
                            items(rooms, key = { it.roomCode }) { room ->
                                PublicRoomCard(room = room, onJoin = { onJoinRoomCode(room.roomCode) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PublicRoomCard(room: MultiplayerRoom, onJoin: () -> Unit) {
    val arena = ArenaTheme.fromId(room.arenaId)
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onJoin),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StageEmblemIcon(
                theme = arena,
                accent = Color(arena.accentHex),
                modifier = Modifier.size(26.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text("Room ${room.roomCode}", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${arena.displayName} • ${room.memberUids.size}/${room.maxPlayers} players", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text("JOIN", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun OnlineRoomLobbyContent(
    currentUserId: String,
    activeRoom: MultiplayerRoom,
    roomPlayers: List<RoomPlayer>,
    onToggleReady: (Boolean) -> Unit,
    onChangeRoomArena: (ArenaTheme) -> Unit,
    onChangeRoomEndless: (Boolean) -> Unit = {},
    onStartMatch: () -> Unit,
    onLeaveRoom: () -> Unit,
    onStatusMessage: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val shareBaseUrl = stringResource(R.string.share_game_url)
    val isHost = activeRoom.hostId == currentUserId
    val localPlayer = roomPlayers.firstOrNull { it.userId == currentUserId }
    val currentArena = ArenaTheme.fromId(activeRoom.arenaId)

    BoxWithConstraints(modifier = Modifier.widthIn(max = 980.dp).fillMaxSize()) {
        val isLandscape = maxWidth > maxHeight && maxWidth >= 560.dp

        @Composable
        fun RoomHeaderCard() {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("ROOM CODE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = activeRoom.roomCode,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.tertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val inviteText = "Join my Venom 3D Serpent Arena room (${activeRoom.roomCode})!\n" +
                                        "Open in Venom: venom://join?room=${activeRoom.roomCode}\n" +
                                        "Room link: $shareBaseUrl/?room=${activeRoom.roomCode}"
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "Join my Venom Room ${activeRoom.roomCode}")
                                        putExtra(Intent.EXTRA_TEXT, inviteText)
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(sendIntent, "Share Room Invite"))
                                    }.onFailure {
                                        onStatusMessage("No compatible sharing app found on this device")
                                    }
                                },
                                modifier = Modifier.height(48.dp).testTag("mp_share_room_link_button"),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = "Share room link", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("INVITE", style = MaterialTheme.typography.labelMedium)
                            }
                            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
                                Text(
                                    text = "${roomPlayers.size}/${activeRoom.maxPlayers}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Arena: ${currentArena.displayName}", style = MaterialTheme.typography.bodyMedium)
                    if (isHost) {
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(ArenaTheme.entries, key = { it.id }) { arena ->
                                val selected = arena == currentArena
                                Surface(
                                    onClick = { onChangeRoomArena(arena) },
                                    shape = MaterialTheme.shapes.small,
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        StageEmblemIcon(
                                            theme = arena,
                                            accent = Color(arena.accentHex),
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Text(arena.displayName, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                    if (activeRoom.mode == "private_room" || activeRoom.mode == "multiplayer_battle") {
                        val isEndless = activeRoom.matchDurationSec <= 0L
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isEndless) "Endless Mode • No Time Limit" else "Standard Mode • 3:00 Timer",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isEndless) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (isEndless) "AI snakes & Boss active • Score coin drops" else "Classic Battle Royale timer",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (isHost) {
                                Spacer(Modifier.width(8.dp))
                                Switch(
                                    checked = isEndless,
                                    onCheckedChange = onChangeRoomEndless,
                                    modifier = Modifier.testTag("mp_private_endless_switch"),
                                )
                            }
                        }
                    }
                }
            }
        }

        @Composable
        fun RoomActionsRow() {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onLeaveRoom,
                    modifier = Modifier.height(50.dp).testTag("mp_leave_room_button"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Leave room")
                    Spacer(Modifier.width(6.dp))
                    Text("LEAVE")
                }

                if (!isHost) {
                    val isReady = localPlayer?.ready == true
                    Button(
                        onClick = { onToggleReady(!isReady) },
                        modifier = Modifier.weight(1f).height(50.dp).testTag("mp_ready_button"),
                    ) {
                        Text(if (isReady) "READY ✓" else "MARK READY", style = MaterialTheme.typography.labelLarge)
                    }
                } else {
                    Button(
                        onClick = onStartMatch,
                        modifier = Modifier.weight(1f).height(50.dp).testTag("mp_start_match_button"),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("START MATCH", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        if (isLandscape) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.48f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RoomHeaderCard()
                }
                Column(
                    modifier = Modifier.weight(0.52f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("CONTENDERS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(roomPlayers, key = { it.userId }) { player ->
                            OnlineRoomPlayerCard(
                                player = player,
                                isSelf = player.userId == currentUserId,
                                isHost = player.userId == activeRoom.hostId,
                            )
                        }
                    }
                    RoomActionsRow()
                }
            }
        } else {
            Column(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RoomHeaderCard()
                Text("CONTENDERS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(roomPlayers, key = { it.userId }) { player ->
                        OnlineRoomPlayerCard(
                            player = player,
                            isSelf = player.userId == currentUserId,
                            isHost = player.userId == activeRoom.hostId,
                        )
                    }
                }
                RoomActionsRow()
            }
        }
    }
}

@Composable
private fun OnlineRoomPlayerCard(player: RoomPlayer, isSelf: Boolean, isHost: Boolean) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, if (isSelf) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PlayerAvatarImage(
                avatarId = player.avatarId,
                size = 38.dp,
                borderColor = if (isSelf) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                borderWidth = 1.5.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = player.displayName + if (isHost) " (Host)" else "",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Skin: ${player.skinId}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = if (player.ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (player.ready) "READY" else "WAITING",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (player.ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
