package com.example.data

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.model.ArenaTheme
import com.example.model.RoomPlayer
import com.example.model.UserProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.cos
import kotlin.math.sin

data class BtDeviceItem(
    val name: String,
    val address: String,
    val paired: Boolean,
)

data class BluetoothLobbyState(
    val active: Boolean = false,
    val isHost: Boolean = false,
    val hostId: String = "",
    val roomLabel: String = "Bluetooth Arena",
    val arenaId: String = ArenaTheme.CLASSIC_DARK.id,
    val fillWithBots: Boolean = true,
    val status: String = "waiting", // waiting, countdown, playing, finished
    val countdownSec: Int? = null,
    val winnerUid: String? = null,
    val winnerName: String? = null,
    val players: List<RoomPlayer> = emptyList(),
)

@SuppressLint("MissingPermission")
class BluetoothMultiplayerManager(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val bluetoothManager: BluetoothManager? =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    private val _pairedDevices = MutableStateFlow<List<BtDeviceItem>>(emptyList())
    val pairedDevices: StateFlow<List<BtDeviceItem>> = _pairedDevices.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<BtDeviceItem>>(emptyList())
    val discoveredDevices: StateFlow<List<BtDeviceItem>> = _discoveredDevices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _isConnecting = MutableStateFlow(false)
    val isConnecting: StateFlow<Boolean> = _isConnecting.asStateFlow()

    private val _lobbyState = MutableStateFlow(BluetoothLobbyState())
    val lobbyState: StateFlow<BluetoothLobbyState> = _lobbyState.asStateFlow()

    private val _errorEvents = MutableStateFlow<String?>(null)
    val errorEvents: StateFlow<String?> = _errorEvents.asStateFlow()

    private var serverSocket: BluetoothServerSocket? = null
    private var acceptJob: Job? = null
    private var connectJob: Job? = null
    private var receiverRegistered = false

    private class PeerConnection(
        val key: String,
        val socket: BluetoothSocket,
        val writer: BufferedWriter,
        @Volatile var uid: String? = null,
    ) {
        val controlQueue: Channel<String> = Channel(Channel.UNLIMITED)
        val latestStates: ConcurrentHashMap<String, String> = ConcurrentHashMap()
        val wakeSignal: Channel<Unit> = Channel(Channel.CONFLATED)
        var writerJob: Job? = null
    }

    private val hostPeers = ConcurrentHashMap<String, PeerConnection>()
    private var clientPeer: PeerConnection? = null
    private val playerMap = ConcurrentHashMap<String, RoomPlayer>()
    private var localProfileSnapshot: UserProfile? = null
    private var localUid: String = "local_player"

    private val discoveryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    if (!hasScanPermission()) return
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    device ?: return
                    val addr = device.address ?: return
                    val devName = try {
                        device.name?.takeIf { it.isNotBlank() } ?: "Nearby Player"
                    } catch (_: SecurityException) {
                        "Nearby Player"
                    }
                    val paired = try {
                        device.bondState == BluetoothDevice.BOND_BONDED
                    } catch (_: SecurityException) {
                        false
                    }
                    val item = BtDeviceItem(name = devName, address = addr, paired = paired)
                    val current = _discoveredDevices.value.toMutableList()
                    val idx = current.indexOfFirst { it.address == addr }
                    if (idx >= 0) current[idx] = item else current.add(item)
                    _discoveredDevices.value = current
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _isScanning.value = false
                }
            }
        }
    }

    fun isBluetoothSupported(): Boolean = adapter != null

    fun isBluetoothEnabled(): Boolean = try {
        adapter?.isEnabled == true
    } catch (_: SecurityException) {
        false
    }

    fun requiredPermissions(): Array<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_ADVERTISE,
        )
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    fun hasRequiredPermissions(): Boolean = requiredPermissions().all { perm ->
        ContextCompat.checkSelfPermission(appContext, perm) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasConnectPermission(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }

    private fun hasScanPermission(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
    } else {
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    fun refreshPairedDevices() {
        val bt = adapter ?: return
        if (!hasConnectPermission()) return
        try {
            val bonded = bt.bondedDevices.orEmpty().map { dev ->
                BtDeviceItem(
                    name = dev.name?.takeIf { it.isNotBlank() } ?: dev.address,
                    address = dev.address,
                    paired = true,
                )
            }.sortedBy { it.name.lowercase() }
            _pairedDevices.value = bonded
        } catch (e: SecurityException) {
            _errorEvents.value = "Bluetooth permission required to list devices"
        }
    }

    fun startDiscovery() {
        val bt = adapter
        if (bt == null) {
            _errorEvents.value = "Bluetooth is not supported on this device"
            return
        }
        if (!hasRequiredPermissions()) {
            _errorEvents.value = "Grant Nearby Devices permission to scan"
            return
        }
        if (!isBluetoothEnabled()) {
            _errorEvents.value = "Turn on Bluetooth first"
            return
        }
        refreshPairedDevices()
        registerReceiverIfNeeded()
        try {
            if (bt.isDiscovering) bt.cancelDiscovery()
            _discoveredDevices.value = emptyList()
            val started = bt.startDiscovery()
            _isScanning.value = started
            if (!started) {
                _errorEvents.value = "Could not start Bluetooth scan — ensure Bluetooth is enabled"
            }
        } catch (e: Exception) {
            _isScanning.value = false
            _errorEvents.value = e.localizedMessage ?: "Failed to start Bluetooth scan"
        }
    }

    fun stopDiscovery() {
        val bt = adapter ?: return
        if (!hasScanPermission()) return
        try {
            if (bt.isDiscovering) bt.cancelDiscovery()
        } catch (_: Exception) {
        }
        _isScanning.value = false
    }

    fun hostArena(profile: UserProfile, preferredArena: ArenaTheme) {
        val bt = adapter
        if (bt == null) {
            _errorEvents.value = "Bluetooth is not supported on this device"
            return
        }
        if (!hasRequiredPermissions()) {
            _errorEvents.value = "Nearby Devices permission required to host"
            return
        }
        if (!isBluetoothEnabled()) {
            _errorEvents.value = "Please enable Bluetooth to host an arena"
            return
        }
        leaveSession()
        stopDiscovery()

        localUid = profile.userId.ifBlank { "bt_host_${System.currentTimeMillis() % 10000}" }
        localProfileSnapshot = profile
        playerMap.clear()

        val hostPlayer = createRoomPlayer(uid = localUid, profile = profile, spawnIndex = 0, ready = true)
        playerMap[localUid] = hostPlayer

        val deviceLabel = try {
            bt.name?.takeIf { it.isNotBlank() } ?: "Bluetooth Host"
        } catch (_: SecurityException) {
            "Bluetooth Host"
        }

        _lobbyState.value = BluetoothLobbyState(
            active = true,
            isHost = true,
            hostId = localUid,
            roomLabel = deviceLabel,
            arenaId = preferredArena.id,
            fillWithBots = true,
            status = "waiting",
            players = listOf(hostPlayer),
        )

        acceptJob = scope.launch {
            try {
                val srv = bt.listenUsingRfcommWithServiceRecord(SERVICE_NAME, SERVICE_UUID)
                serverSocket = srv
                while (true) {
                    val socket = try {
                        srv.accept()
                    } catch (e: IOException) {
                        break
                    }
                    handleIncomingHostSocket(socket)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Bluetooth host server stopped", e)
                if (_lobbyState.value.active) {
                    _errorEvents.value = e.localizedMessage ?: "Bluetooth host stopped"
                }
            }
        }
    }

    fun joinDevice(address: String, profile: UserProfile) {
        val bt = adapter
        if (bt == null) {
            _errorEvents.value = "Bluetooth is not supported on this device"
            return
        }
        if (!hasRequiredPermissions()) {
            _errorEvents.value = "Nearby Devices permission required to connect"
            return
        }
        if (!isBluetoothEnabled()) {
            _errorEvents.value = "Enable Bluetooth before connecting"
            return
        }
        leaveSession()
        stopDiscovery()

        localUid = "bt_guest_${(System.currentTimeMillis() % 100000L)}_${(10..99).random()}"
        localProfileSnapshot = profile
        _isConnecting.value = true

        connectJob = scope.launch {
            try {
                val device = bt.getRemoteDevice(address)
                val socket = device.createRfcommSocketToServiceRecord(SERVICE_UUID)
                socket.connect()
                val writer = BufferedWriter(OutputStreamWriter(socket.outputStream, Charsets.UTF_8))
                val peer = PeerConnection(key = address, socket = socket, writer = writer)
                clientPeer = peer
                startPeerWriter(peer)

                val devLabel = try {
                    device.name?.takeIf { it.isNotBlank() } ?: "Host Arena"
                } catch (_: SecurityException) {
                    "Host Arena"
                }

                playerMap.clear()
                val localPlayer = createRoomPlayer(uid = localUid, profile = profile, spawnIndex = 1, ready = true)
                playerMap[localUid] = localPlayer

                _lobbyState.value = BluetoothLobbyState(
                    active = true,
                    isHost = false,
                    hostId = "",
                    roomLabel = devLabel,
                    arenaId = ArenaTheme.CLASSIC_DARK.id,
                    fillWithBots = true,
                    status = "waiting",
                    players = listOf(localPlayer),
                )
                _isConnecting.value = false

                enqueueControl(
                    peer,
                    "HELLO|${clean(localUid)}|${clean(profile.displayName)}|${clean(profile.equippedSkin)}|${clean(profile.equippedEye)}|${clean(profile.equippedAccessory)}|${clean(profile.equippedTrail)}"
                )

                readLoop(socket) { line ->
                    handleClientMessage(line)
                }

                // If socket closed unexpectedly while this client session was still active, notify UI
                if (clientPeer === peer && _lobbyState.value.active) {
                    _errorEvents.value = "Lost connection to Bluetooth host"
                    leaveSession()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Bluetooth connect failed", e)
                _isConnecting.value = false
                _errorEvents.value = "Could not connect to host. Ensure the host opened Bluetooth Arena."
                leaveSession()
            }
        }
    }

    private fun handleIncomingHostSocket(socket: BluetoothSocket) {
        scope.launch {
            val key = socket.remoteDevice?.address ?: "peer_${System.nanoTime()}"
            val writer = BufferedWriter(OutputStreamWriter(socket.outputStream, Charsets.UTF_8))
            val peer = PeerConnection(key = key, socket = socket, writer = writer)
            hostPeers[key] = peer
            startPeerWriter(peer)
            readLoop(socket) { line ->
                handleHostMessage(peer, line)
            }
            hostPeers.remove(key)
            peer.writerJob?.cancel()
            val removedUid = peer.uid
            if (removedUid != null) {
                playerMap.remove(removedUid)
                syncHostLobbyPlayersAndBroadcast()
            }
        }
    }

    private fun readLoop(socket: BluetoothSocket, onLine: (String) -> Unit) {
        try {
            val reader = BufferedReader(InputStreamReader(socket.inputStream, Charsets.UTF_8))
            while (socket.isConnected) {
                val line = reader.readLine() ?: break
                if (line.isNotBlank()) onLine(line)
            }
        } catch (_: IOException) {
            // Disconnected cleanly or peer closed
        } finally {
            try {
                socket.close()
            } catch (_: IOException) {
            }
        }
    }

    private fun handleHostMessage(peer: PeerConnection, line: String) {
        val parts = line.split('|')
        val type = parts.firstOrNull() ?: return
        when (type) {
            "HELLO" -> {
                if (parts.size < 7) return
                val uid = parts[1]
                peer.uid = uid
                val spawnIdx = playerMap.size
                val player = RoomPlayer(
                    id = uid,
                    userId = uid,
                    roomId = "bluetooth",
                    visibility = "bluetooth",
                    displayName = parts[2].ifBlank { "Friend" },
                    skinId = parts[3].ifBlank { "emerald_viper" },
                    eyeId = parts[4].ifBlank { "classic_reptile" },
                    accessoryId = parts[5].ifBlank { "none" },
                    trailId = parts[6].ifBlank { "standard_spark" },
                    ready = true,
                    alive = true,
                    posX = cos(spawnIdx * 1.3) * 18.0,
                    posZ = sin(spawnIdx * 1.3) * 18.0,
                    angle = spawnIdx * 1.3 + Math.PI,
                )
                playerMap[uid] = player
                syncHostLobbyPlayersAndBroadcast()
            }
            "READY" -> {
                val uid = peer.uid ?: return
                val ready = parts.getOrNull(1)?.toBooleanStrictOrNull() ?: true
                playerMap[uid]?.let { cur ->
                    playerMap[uid] = cur.copy(ready = ready)
                    syncHostLobbyPlayersAndBroadcast()
                }
            }
            "STATE" -> {
                val updated = parseStatePacket(parts) ?: return
                playerMap[updated.userId] = updated
                refreshLobbyPlayersSnapshot()
                // Coalesced non-blocking relay to all other clients
                hostPeers.values.forEach { other ->
                    if (other.key != peer.key) {
                        enqueueState(other, updated.userId, line)
                    }
                }
            }
            "LEAVE" -> {
                val uid = peer.uid ?: return
                playerMap.remove(uid)
                syncHostLobbyPlayersAndBroadcast()
            }
        }
    }

    private fun handleClientMessage(line: String) {
        val parts = line.split('|')
        val type = parts.firstOrNull() ?: return
        when (type) {
            "PLAYERS" -> {
                // PLAYERS|hostId|arenaId|fillBots|p1;p2;...
                if (parts.size < 5) return
                val hostId = parts[1]
                val arenaId = parts[2]
                val fillBots = parts[3].toBooleanStrictOrNull() ?: true
                val entries = parts[4].split(';').filter { it.isNotBlank() }
                val newMap = HashMap<String, RoomPlayer>()
                for (entry in entries) {
                    val f = entry.split(',')
                    if (f.size < 10) continue
                    val uid = f[0]
                    newMap[uid] = RoomPlayer(
                        id = uid,
                        userId = uid,
                        roomId = "bluetooth",
                        visibility = "bluetooth",
                        displayName = f[1],
                        skinId = f[2],
                        eyeId = f[3],
                        accessoryId = f[4],
                        trailId = f[5],
                        ready = f[6].toBooleanStrictOrNull() ?: true,
                        alive = true,
                        posX = f[7].toDoubleOrNull() ?: 0.0,
                        posZ = f[8].toDoubleOrNull() ?: 0.0,
                        angle = f[9].toDoubleOrNull() ?: 0.0,
                    )
                }
                playerMap.clear()
                playerMap.putAll(newMap)
                _lobbyState.value = _lobbyState.value.copy(
                    hostId = hostId,
                    arenaId = arenaId,
                    fillWithBots = fillBots,
                    players = playerMap.values.toList(),
                )
            }
            "ARENA" -> {
                val arenaId = parts.getOrNull(1) ?: return
                val fillBots = parts.getOrNull(2)?.toBooleanStrictOrNull() ?: _lobbyState.value.fillWithBots
                _lobbyState.value = _lobbyState.value.copy(arenaId = arenaId, fillWithBots = fillBots)
            }
            "COUNTDOWN" -> {
                val sec = parts.getOrNull(1)?.toIntOrNull()
                _lobbyState.value = _lobbyState.value.copy(status = "countdown", countdownSec = sec)
            }
            "START" -> {
                val arenaId = parts.getOrNull(1) ?: _lobbyState.value.arenaId
                val fillBots = parts.getOrNull(2)?.toBooleanStrictOrNull() ?: _lobbyState.value.fillWithBots
                _lobbyState.value = _lobbyState.value.copy(
                    arenaId = arenaId,
                    fillWithBots = fillBots,
                    status = "playing",
                    countdownSec = null,
                    winnerUid = null,
                    winnerName = null,
                )
            }
            "STATE" -> {
                val updated = parseStatePacket(parts) ?: return
                if (updated.userId != localUid) {
                    playerMap[updated.userId] = updated
                    refreshLobbyPlayersSnapshot()
                }
            }
            "END" -> {
                val winUid = parts.getOrNull(1)?.takeIf { it.isNotBlank() }
                val winName = parts.getOrNull(2)?.takeIf { it.isNotBlank() }
                _lobbyState.value = _lobbyState.value.copy(
                    status = "finished",
                    winnerUid = winUid,
                    winnerName = winName,
                )
            }
            "RESET" -> {
                _lobbyState.value = _lobbyState.value.copy(
                    status = "waiting",
                    countdownSec = null,
                    winnerUid = null,
                    winnerName = null,
                )
            }
            "LEAVE" -> {
                _errorEvents.value = "Bluetooth host closed the arena"
                leaveSession()
            }
        }
    }

    fun updateArenaSettings(arena: ArenaTheme, fillWithBots: Boolean) {
        val state = _lobbyState.value
        if (!state.active || !state.isHost) return
        _lobbyState.value = state.copy(arenaId = arena.id, fillWithBots = fillWithBots)
        broadcastFromHost("ARENA|${arena.id}|$fillWithBots")
    }

    fun toggleGuestReady(ready: Boolean) {
        val state = _lobbyState.value
        if (!state.active || state.isHost) return
        playerMap[localUid]?.let { cur ->
            playerMap[localUid] = cur.copy(ready = ready)
            refreshLobbyPlayersSnapshot()
        }
        clientPeer?.let { peer ->
            enqueueControl(peer, "READY|$ready")
        }
    }

    fun hostStartCountdownAndMatch() {
        val state = _lobbyState.value
        if (!state.active || !state.isHost) return
        scope.launch {
            for (c in 3 downTo 1) {
                if (!_lobbyState.value.active) return@launch
                _lobbyState.value = _lobbyState.value.copy(status = "countdown", countdownSec = c)
                broadcastFromHost("COUNTDOWN|$c")
                delay(850L)
            }
            if (!_lobbyState.value.active) return@launch
            val cur = _lobbyState.value
            _lobbyState.value = cur.copy(status = "playing", countdownSec = null, winnerUid = null, winnerName = null)
            broadcastFromHost("START|${cur.arenaId}|${cur.fillWithBots}")
        }
    }

    fun sendLiveState(
        posX: Float,
        posZ: Float,
        angle: Float,
        length: Int,
        score: Int,
        kills: Int,
        alive: Boolean,
        boosting: Boolean,
    ) {
        val state = _lobbyState.value
        if (!state.active || state.status != "playing") return
        val p = localProfileSnapshot ?: return
        val packet = buildString {
            append("STATE|")
            append(clean(localUid)).append('|')
            append(String.format(java.util.Locale.US, "%.2f", posX)).append('|')
            append(String.format(java.util.Locale.US, "%.2f", posZ)).append('|')
            append(String.format(java.util.Locale.US, "%.3f", angle)).append('|')
            append(length).append('|')
            append(score).append('|')
            append(kills).append('|')
            append(alive).append('|')
            append(boosting).append('|')
            append(clean(p.equippedSkin)).append('|')
            append(clean(p.equippedEye)).append('|')
            append(clean(p.equippedAccessory)).append('|')
            append(clean(p.equippedTrail)).append('|')
            append(clean(p.displayName))
        }
        if (state.isHost) {
            hostPeers.values.forEach { peer ->
                enqueueState(peer, localUid, packet)
            }
        } else {
            clientPeer?.let { peer ->
                enqueueState(peer, localUid, packet)
            }
        }
    }

    fun hostFinishMatch(winnerUid: String?, winnerName: String?) {
        val state = _lobbyState.value
        if (!state.active || !state.isHost) return
        _lobbyState.value = state.copy(status = "finished", winnerUid = winnerUid, winnerName = winnerName)
        broadcastFromHost("END|${clean(winnerUid ?: "")}|${clean(winnerName ?: "")}")
    }

    fun resetToWaitingIfHost() {
        val state = _lobbyState.value
        if (!state.active) return
        _lobbyState.value = state.copy(status = "waiting", countdownSec = null, winnerUid = null, winnerName = null)
        if (state.isHost) {
            broadcastFromHost("RESET")
            syncHostLobbyPlayersAndBroadcast()
        }
    }

    fun localSessionUid(): String = localUid

    fun clearError() {
        _errorEvents.value = null
    }

    fun leaveSession() {
        stopDiscovery()
        val wasHost = _lobbyState.value.isHost
        val oldHostPeers = hostPeers.values.toList()
        hostPeers.clear()
        val oldClient = clientPeer
        clientPeer = null

        connectJob?.cancel()
        connectJob = null
        acceptJob?.cancel()
        acceptJob = null
        try {
            serverSocket?.close()
        } catch (_: IOException) {
        }
        serverSocket = null

        val goodbyeLine = if (wasHost) "LEAVE|host" else "LEAVE|${clean(localUid)}"
        if (oldHostPeers.isNotEmpty() || oldClient != null) {
            scope.launch {
                oldHostPeers.forEach { peer -> sendGoodbyeAndClose(peer, goodbyeLine) }
                if (oldClient != null) {
                    sendGoodbyeAndClose(oldClient, goodbyeLine)
                }
            }
        }

        playerMap.clear()
        _isConnecting.value = false
        _lobbyState.value = BluetoothLobbyState()
    }

    fun release() {
        stopDiscovery()
        hostPeers.values.forEach { closePeerSync(it) }
        hostPeers.clear()
        clientPeer?.let { closePeerSync(it) }
        clientPeer = null
        try {
            serverSocket?.close()
        } catch (_: IOException) {
        }
        serverSocket = null
        playerMap.clear()
        _isConnecting.value = false
        _lobbyState.value = BluetoothLobbyState()
        if (receiverRegistered) {
            try {
                appContext.unregisterReceiver(discoveryReceiver)
            } catch (_: Exception) {
            }
            receiverRegistered = false
        }
        scope.cancel()
    }

    private fun syncHostLobbyPlayersAndBroadcast() {
        val list = playerMap.values.toList()
        val state = _lobbyState.value
        _lobbyState.value = state.copy(players = list)
        val encoded = list.joinToString(";") { p ->
            listOf(
                clean(p.userId),
                clean(p.displayName),
                clean(p.skinId),
                clean(p.eyeId),
                clean(p.accessoryId),
                clean(p.trailId),
                p.ready.toString(),
                String.format(java.util.Locale.US, "%.2f", p.posX),
                String.format(java.util.Locale.US, "%.2f", p.posZ),
                String.format(java.util.Locale.US, "%.3f", p.angle),
            ).joinToString(",")
        }
        broadcastFromHost("PLAYERS|${clean(state.hostId)}|${clean(state.arenaId)}|${state.fillWithBots}|$encoded")
    }

    private fun refreshLobbyPlayersSnapshot() {
        _lobbyState.value = _lobbyState.value.copy(players = playerMap.values.toList())
    }

    private fun broadcastFromHost(line: String) {
        hostPeers.values.forEach { peer ->
            enqueueControl(peer, line)
        }
    }

    private fun enqueueControl(peer: PeerConnection, line: String) {
        if (peer.controlQueue.trySend(line).isSuccess) {
            peer.wakeSignal.trySend(Unit)
        }
    }

    private fun enqueueState(peer: PeerConnection, senderKey: String, line: String) {
        peer.latestStates[senderKey] = line
        peer.wakeSignal.trySend(Unit)
    }

    private fun startPeerWriter(peer: PeerConnection) {
        peer.writerJob?.cancel()
        peer.writerJob = scope.launch {
            try {
                while (isActive && peer.socket.isConnected) {
                    var sentAny = false
                    while (true) {
                        val ctrl = peer.controlQueue.tryReceive().getOrNull() ?: break
                        peer.writer.write(ctrl)
                        peer.writer.newLine()
                        sentAny = true
                    }
                    if (peer.latestStates.isNotEmpty()) {
                        for (entry in peer.latestStates.entries) {
                            val senderKey = entry.key
                            val pkt = entry.value
                            peer.latestStates.remove(senderKey, pkt)
                            peer.writer.write(pkt)
                            peer.writer.newLine()
                            sentAny = true
                        }
                    }
                    if (sentAny) {
                        peer.writer.flush()
                    } else {
                        peer.wakeSignal.receive()
                    }
                }
            } catch (_: IOException) {
                try {
                    peer.socket.close()
                } catch (_: IOException) {
                }
            } catch (_: ClosedReceiveChannelException) {
                // Clean shutdown
            } finally {
                peer.controlQueue.close()
                peer.wakeSignal.close()
            }
        }
    }

    private suspend fun sendGoodbyeAndClose(peer: PeerConnection, line: String) {
        withTimeoutOrNull(80L) {
            peer.writerJob?.cancelAndJoin()
        }
        try {
            if (peer.socket.isConnected) {
                peer.writer.write(line)
                peer.writer.newLine()
                peer.writer.flush()
            }
        } catch (_: IOException) {
        } finally {
            closePeerSync(peer)
        }
    }

    private fun closePeerSync(peer: PeerConnection) {
        peer.writerJob?.cancel()
        peer.controlQueue.close()
        peer.wakeSignal.close()
        try {
            peer.socket.close()
        } catch (_: IOException) {
        }
    }

    private fun parseStatePacket(parts: List<String>): RoomPlayer? {
        if (parts.size < 15) return null
        val uid = parts[1]
        return RoomPlayer(
            id = uid,
            userId = uid,
            roomId = "bluetooth",
            visibility = "bluetooth",
            posX = parts[2].toDoubleOrNull() ?: 0.0,
            posZ = parts[3].toDoubleOrNull() ?: 0.0,
            angle = parts[4].toDoubleOrNull() ?: 0.0,
            length = parts[5].toLongOrNull() ?: 12L,
            score = parts[6].toLongOrNull() ?: 0L,
            kills = parts[7].toLongOrNull() ?: 0L,
            alive = parts[8].toBooleanStrictOrNull() ?: true,
            boosting = parts[9].toBooleanStrictOrNull() ?: false,
            skinId = parts[10].ifBlank { "emerald_viper" },
            eyeId = parts[11].ifBlank { "classic_reptile" },
            accessoryId = parts[12].ifBlank { "none" },
            trailId = parts[13].ifBlank { "standard_spark" },
            displayName = parts[14].ifBlank { "Player" },
            ready = true,
        )
    }

    private fun createRoomPlayer(uid: String, profile: UserProfile, spawnIndex: Int, ready: Boolean): RoomPlayer {
        val ang = (spawnIndex % 8) * (Math.PI / 4.0)
        val r = 18.0
        return RoomPlayer(
            id = uid,
            userId = uid,
            roomId = "bluetooth",
            visibility = "bluetooth",
            displayName = profile.displayName,
            skinId = profile.equippedSkin,
            eyeId = profile.equippedEye,
            accessoryId = profile.equippedAccessory,
            trailId = profile.equippedTrail,
            ready = ready,
            alive = true,
            posX = cos(ang) * r,
            posZ = sin(ang) * r,
            angle = ang + Math.PI,
        )
    }

    private fun registerReceiverIfNeeded() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        ContextCompat.registerReceiver(appContext, discoveryReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        receiverRegistered = true
    }

    private fun clean(s: String): String =
        s.replace('|', ' ').replace(';', ' ').replace(',', ' ').replace('\n', ' ').replace('\r', ' ').trim()

    companion object {
        private const val TAG = "BluetoothMP"
        private const val SERVICE_NAME = "VenomBT"
        val SERVICE_UUID: UUID = UUID.fromString("8e2c4b90-6f7a-4d1c-9e3b-5a1f7c8d2041")
    }
}
