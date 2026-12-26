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
import com.example.engine.SkillPickupSyncState
import com.example.model.ArenaTheme
import com.example.model.RoomPlayer
import com.example.model.UserProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.BufferOverflow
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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class BtDeviceItem(
    val name: String,
    val address: String,
    val paired: Boolean,
)

data class BtRespawnEvent(
    val uid: String,
    val x: Float,
    val z: Float,
    val angle: Float,
    val score: Int,
    val length: Int,
    val kills: Int,
    val mass: Float,
)

data class BtLootDropEvent(
    val x: Float,
    val z: Float,
    val coinCount: Int,
    val eventId: Long = 0L,
    val spinePoints: FloatArray = FloatArray(0),
    val lootSizeScale: Float = 1.0f,
)

data class BtBossTransferEvent(
    val newBossUid: String,
    val defeatedBossName: String,
    val killerName: String,
)

data class BluetoothLobbyState(
    val active: Boolean = false,
    val isHost: Boolean = false,
    val hostId: String = "",
    val roomLabel: String = "Bluetooth Arena",
    val arenaId: String = ArenaTheme.CLASSIC_DARK.id,
    val fillWithBots: Boolean = true,
    val endlessMode: Boolean = false,
    val status: String = "waiting", // waiting, countdown, playing, finished
    val countdownSec: Int? = null,
    val winnerUid: String? = null,
    val winnerName: String? = null,
    val players: List<RoomPlayer> = emptyList(),
    val syncedBots: List<RoomPlayer> = emptyList(),
    val syncedPickups: List<SkillPickupSyncState> = emptyList(),
)

interface BluetoothController {
    val pairedDevices: StateFlow<List<BtDeviceItem>>
    val discoveredDevices: StateFlow<List<BtDeviceItem>>
    val isScanning: StateFlow<Boolean>
    val isConnecting: StateFlow<Boolean>
    val lobbyState: StateFlow<BluetoothLobbyState>
    val errorEvents: StateFlow<String?>

    fun isBluetoothSupported(): Boolean
    fun isBluetoothEnabled(): Boolean
    fun requiredPermissions(): Array<String>
    fun hasRequiredPermissions(): Boolean
    fun refreshPairedDevices()
    fun startDiscovery()
    fun stopDiscovery()
    fun hostArena(profile: UserProfile, preferredArena: ArenaTheme)
    fun joinDevice(address: String, profile: UserProfile)
    fun updateArenaSettings(arena: ArenaTheme, fillWithBots: Boolean, endlessMode: Boolean = lobbyState.value.endlessMode)
    fun toggleGuestReady(ready: Boolean)
    fun hostStartCountdownAndMatch()
    fun sendLiveState(
        posX: Float,
        posZ: Float,
        angle: Float,
        length: Int,
        score: Int,
        kills: Int,
        alive: Boolean,
        boosting: Boolean,
        activeSkill: String = "",
    )
    fun sendHostBotStates(bots: List<RoomPlayer>)
    fun sendHostPickups(pickups: List<SkillPickupSyncState>)
    fun sendGuestPickupClaim(pickupId: Int, epoch: Int)
    fun drainGuestPickupClaims(): List<Pair<Int, Int>>
    fun sendPlayerRespawn(
        uid: String,
        x: Float,
        z: Float,
        angle: Float,
        score: Int,
        length: Int,
        kills: Int,
        mass: Float,
    )
    fun drainRespawnEvents(): List<BtRespawnEvent>
    fun sendLootDrop(x: Float, z: Float, coinCount: Int, eventId: Long = 0L, spinePoints: FloatArray = FloatArray(0), lootSizeScale: Float = 1.0f) {}
    fun drainLootDropEvents(): List<BtLootDropEvent> = emptyList()
    fun sendBossTransfer(newBossUid: String, defeatedBossName: String, killerName: String) {}
    fun drainBossTransferEvents(): List<BtBossTransferEvent> = emptyList()
    fun hostFinishMatch(winnerUid: String?, winnerName: String?)
    fun resetToWaitingIfHost()
    fun localSessionUid(): String
    fun clearError()
    fun leaveSession()
    fun release()
}

@SuppressLint("MissingPermission")
class BluetoothMultiplayerManager(
    context: Context,
) : BluetoothController {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val bluetoothManager: BluetoothManager? =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    private val _pairedDevices = MutableStateFlow<List<BtDeviceItem>>(emptyList())
    override val pairedDevices: StateFlow<List<BtDeviceItem>> = _pairedDevices.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<BtDeviceItem>>(emptyList())
    override val discoveredDevices: StateFlow<List<BtDeviceItem>> = _discoveredDevices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    override val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _isConnecting = MutableStateFlow(false)
    override val isConnecting: StateFlow<Boolean> = _isConnecting.asStateFlow()

    private val _lobbyState = MutableStateFlow(BluetoothLobbyState())
    override val lobbyState: StateFlow<BluetoothLobbyState> = _lobbyState.asStateFlow()

    private val _errorEvents = MutableStateFlow<String?>(null)
    override val errorEvents: StateFlow<String?> = _errorEvents.asStateFlow()

    private var serverSocket: BluetoothServerSocket? = null
    private var acceptJob: Job? = null
    private var connectJob: Job? = null
    private var countdownJob: Job? = null
    private var receiverRegistered = false

    private class PeerConnection(
        val key: String,
        val socket: BluetoothSocket,
        val writer: BufferedWriter,
        @Volatile var uid: String? = null,
    ) {
        // Bounded control channel prevents unbounded memory growth over multi-hour Endless sessions
        val controlQueue: Channel<String> = Channel(capacity = 256, onBufferOverflow = BufferOverflow.DROP_OLDEST)
        val latestStates: ConcurrentHashMap<String, String> = ConcurrentHashMap()
        val wakeSignal: Channel<Unit> = Channel(Channel.CONFLATED)
        var writerJob: Job? = null
        var heartbeatJob: Job? = null
    }

    private val hostPeers = ConcurrentHashMap<String, PeerConnection>()
    private var clientPeer: PeerConnection? = null
    private val playerMap = ConcurrentHashMap<String, RoomPlayer>()
    private val lastRemoteSeq = ConcurrentHashMap<String, Long>()
    @Volatile private var localStateSeq = 0L
    @Volatile private var userRequestedLeave = false
    private val guestClaimLock = Any()
    private val guestClaimQueue = ArrayDeque<Pair<Int, Int>>()
    private val respawnLock = Any()
    private val respawnQueue = ArrayDeque<BtRespawnEvent>()
    private val lootLock = Any()
    private val lootQueue = ArrayDeque<BtLootDropEvent>()
    private val bossLock = Any()
    private val bossQueue = ArrayDeque<BtBossTransferEvent>()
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

    override fun isBluetoothSupported(): Boolean = adapter != null

    override fun isBluetoothEnabled(): Boolean = try {
        adapter?.isEnabled == true
    } catch (_: SecurityException) {
        false
    }

    override fun requiredPermissions(): Array<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_ADVERTISE,
        )
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    override fun hasRequiredPermissions(): Boolean = requiredPermissions().all { perm ->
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

    override fun refreshPairedDevices() {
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

    override fun startDiscovery() {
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

    override fun stopDiscovery() {
        val bt = adapter ?: return
        if (!hasScanPermission()) return
        try {
            if (bt.isDiscovering) bt.cancelDiscovery()
        } catch (_: Exception) {
        }
        _isScanning.value = false
    }

    override fun hostArena(profile: UserProfile, preferredArena: ArenaTheme) {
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

    override fun joinDevice(address: String, profile: UserProfile) {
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

        userRequestedLeave = false
        localUid = "bt_guest_${(System.currentTimeMillis() % 100000L)}_${(10..99).random()}"
        localProfileSnapshot = profile
        _isConnecting.value = true

        connectJob = scope.launch {
            var isRejoin = false
            var attempt = 0
            val maxRetries = 3
            while (!userRequestedLeave && attempt <= maxRetries) {
                try {
                    val device = bt.getRemoteDevice(address)
                    val socket = device.createRfcommSocketToServiceRecord(SERVICE_UUID)
                    socket.connect()
                    val writer = BufferedWriter(OutputStreamWriter(socket.outputStream, Charsets.UTF_8))
                    val peer = PeerConnection(key = address, socket = socket, writer = writer)
                    clientPeer = peer
                    startPeerWriter(peer)
                    startPeerHeartbeat(peer)

                    val devLabel = try {
                        device.name?.takeIf { it.isNotBlank() } ?: "Host Arena"
                    } catch (_: SecurityException) {
                        "Host Arena"
                    }

                    if (!isRejoin) {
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
                    }
                    _isConnecting.value = false
                    attempt = 0

                    val cmd = if (isRejoin) "REJOIN" else "HELLO"
                    enqueueControl(
                        peer,
                        "$cmd|${clean(localUid)}|${clean(profile.displayName)}|${clean(profile.equippedSkin)}|${clean(profile.equippedEye)}|${clean(profile.equippedAccessory)}|${clean(profile.equippedTrail)}|${clean(profile.equippedAvatar)}"
                    )

                    readLoop(socket) { line ->
                        handleClientMessage(peer, line)
                    }

                    closePeerSync(peer)
                    if (userRequestedLeave || !_lobbyState.value.active) {
                        break
                    }
                    // Attempt silent reconnect if dropped unexpectedly mid-match
                    val canReconnect = _lobbyState.value.status == "playing" && attempt < maxRetries
                    if (canReconnect) {
                        isRejoin = true
                        attempt++
                        delay(1200L * attempt)
                        continue
                    } else {
                        _errorEvents.value = "Lost connection to Bluetooth host"
                        leaveSession()
                        break
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Bluetooth connect attempt $attempt failed", e)
                    if (isRejoin && !userRequestedLeave && attempt < maxRetries) {
                        attempt++
                        delay(1200L * attempt)
                        continue
                    }
                    _isConnecting.value = false
                    _errorEvents.value = "Could not connect to host. Ensure the host opened Bluetooth Arena."
                    leaveSession()
                    break
                }
            }
        }
    }

    private fun handleIncomingHostSocket(socket: BluetoothSocket) {
        scope.launch {
            val key = socket.remoteDevice?.address ?: "peer_${System.nanoTime()}"
            val writer = try {
                BufferedWriter(OutputStreamWriter(socket.outputStream, Charsets.UTF_8))
            } catch (_: IOException) {
                runCatching { socket.close() }
                return@launch
            }
            val peer = PeerConnection(key = key, socket = socket, writer = writer)
            hostPeers[key] = peer
            startPeerWriter(peer)
            startPeerHeartbeat(peer)
            try {
                readLoop(socket) { line ->
                    handleHostMessage(peer, line)
                }
            } finally {
                hostPeers.remove(key)
                closePeerSync(peer)
                val removedUid = peer.uid
                if (removedUid != null) {
                    if (_lobbyState.value.status == "playing") {
                        playerMap[removedUid]?.let { cur ->
                            val deadPlayer = cur.copy(alive = false, boosting = false)
                            playerMap[removedUid] = deadPlayer
                            refreshLobbyPlayersSnapshot()
                            val deadPkt = formatStatePacket(deadPlayer)
                            hostPeers.values.forEach { other -> enqueueState(other, removedUid, deadPkt) }
                        }
                    } else {
                        playerMap.remove(removedUid)
                        syncHostLobbyPlayersAndBroadcast()
                    }
                }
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
            "PING" -> {
                enqueueControl(peer, "PONG")
            }
            "PONG" -> Unit
            "REJOIN" -> {
                if (parts.size < 7) return
                val uid = parts[1]
                peer.uid = uid
                val existing = playerMap[uid]
                if (existing != null) {
                    refreshLobbyPlayersSnapshot()
                    enqueueControl(peer, "PONG")
                } else {
                    enqueueControl(peer, "LEAVE|busy")
                }
            }
            "HELLO" -> {
                if (parts.size < 7) return
                val curStatus = _lobbyState.value.status
                if (curStatus == "playing" || curStatus == "countdown") {
                    enqueueControl(peer, "LEAVE|busy")
                    return
                }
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
                    avatarId = parts.getOrNull(7)?.ifBlank { "viper" } ?: "viper",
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
                val incomingSeq = parts.getOrNull(16)?.toLongOrNull() ?: 0L
                val prevSeq = lastRemoteSeq[updated.userId] ?: -1L
                if (incomingSeq > 0L && incomingSeq < prevSeq) return
                if (incomingSeq > 0L) lastRemoteSeq[updated.userId] = incomingSeq
                playerMap[updated.userId] = updated
                refreshLobbyPlayersSnapshot()
                // Coalesced non-blocking relay to all other clients
                hostPeers.values.forEach { other ->
                    if (other.key != peer.key) {
                        enqueueState(other, updated.userId, line)
                    }
                }
            }
            "PKC" -> {
                val pickupId = parts.getOrNull(1)?.toIntOrNull() ?: return
                val epoch = parts.getOrNull(2)?.toIntOrNull() ?: return
                synchronized(guestClaimLock) {
                    guestClaimQueue.addLast(pickupId to epoch)
                }
            }
            "RSP" -> {
                val ev = parseRespawnPacket(parts) ?: return
                playerMap[ev.uid]?.let { cur ->
                    playerMap[ev.uid] = cur.copy(
                        alive = true,
                        posX = ev.x.toDouble(),
                        posZ = ev.z.toDouble(),
                        angle = ev.angle.toDouble(),
                        score = ev.score.toLong(),
                        length = ev.length.toLong(),
                        kills = ev.kills.toLong(),
                        boosting = false,
                    )
                }
                refreshLobbyPlayersSnapshot()
                synchronized(respawnLock) { respawnQueue.addLast(ev) }
                hostPeers.values.forEach { other ->
                    if (other.key != peer.key) {
                        enqueueControl(other, line)
                    }
                }
            }
            "LEAVE" -> {
                val uid = peer.uid ?: return
                if (_lobbyState.value.status == "playing") {
                    playerMap[uid]?.let { cur ->
                        val deadPlayer = cur.copy(alive = false, boosting = false)
                        playerMap[uid] = deadPlayer
                        refreshLobbyPlayersSnapshot()
                        val deadPkt = formatStatePacket(deadPlayer)
                        hostPeers.values.forEach { other -> enqueueState(other, uid, deadPkt) }
                    }
                } else {
                    playerMap.remove(uid)
                    syncHostLobbyPlayersAndBroadcast()
                }
            }
        }
    }

    private fun handleClientMessage(peer: PeerConnection, line: String) {
        val parts = line.split('|')
        val type = parts.firstOrNull() ?: return
        when (type) {
            "PING" -> {
                enqueueControl(peer, "PONG")
            }
            "PONG" -> Unit
            "PLAYERS" -> {
                // PLAYERS|hostId|arenaId|fillBots|p1;p2;...|endlessMode(optional)
                if (parts.size < 5) return
                val hostId = parts[1]
                val arenaId = parts[2]
                val fillBots = parts[3].toBooleanStrictOrNull() ?: true
                val endless = parts.getOrNull(5)?.toBooleanStrictOrNull() ?: _lobbyState.value.endlessMode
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
                        avatarId = f.getOrNull(10)?.ifBlank { "viper" } ?: "viper",
                    )
                }
                playerMap.clear()
                playerMap.putAll(newMap)
                _lobbyState.value = _lobbyState.value.copy(
                    hostId = hostId,
                    arenaId = arenaId,
                    fillWithBots = fillBots,
                    endlessMode = endless,
                    players = playerMap.values.toList(),
                )
            }
            "ARENA" -> {
                val arenaId = parts.getOrNull(1) ?: return
                val fillBots = parts.getOrNull(2)?.toBooleanStrictOrNull() ?: _lobbyState.value.fillWithBots
                val endless = parts.getOrNull(3)?.toBooleanStrictOrNull() ?: _lobbyState.value.endlessMode
                _lobbyState.value = _lobbyState.value.copy(
                    arenaId = arenaId,
                    fillWithBots = fillBots,
                    endlessMode = endless,
                )
            }
            "COUNTDOWN" -> {
                val sec = parts.getOrNull(1)?.toIntOrNull()
                _lobbyState.value = _lobbyState.value.copy(status = "countdown", countdownSec = sec)
            }
            "START" -> {
                val arenaId = parts.getOrNull(1) ?: _lobbyState.value.arenaId
                val fillBots = parts.getOrNull(2)?.toBooleanStrictOrNull() ?: _lobbyState.value.fillWithBots
                val endless = parts.getOrNull(3)?.toBooleanStrictOrNull() ?: _lobbyState.value.endlessMode
                synchronized(respawnLock) { respawnQueue.clear() }
                synchronized(lootLock) { lootQueue.clear() }
                lastRemoteSeq.clear()
                localStateSeq = 0L
                for ((uid, p) in playerMap) {
                    playerMap[uid] = p.copy(alive = true, score = 0L, kills = 0L, length = 12L, boosting = false)
                }
                _lobbyState.value = _lobbyState.value.copy(
                    arenaId = arenaId,
                    fillWithBots = fillBots,
                    endlessMode = endless,
                    status = "playing",
                    countdownSec = null,
                    winnerUid = null,
                    winnerName = null,
                    players = playerMap.values.toList(),
                    syncedBots = emptyList(),
                    syncedPickups = emptyList(),
                )
            }
            "RSP" -> {
                val ev = parseRespawnPacket(parts) ?: return
                if (ev.uid != localUid) {
                    playerMap[ev.uid]?.let { cur ->
                        playerMap[ev.uid] = cur.copy(
                            alive = true,
                            posX = ev.x.toDouble(),
                            posZ = ev.z.toDouble(),
                            angle = ev.angle.toDouble(),
                            score = ev.score.toLong(),
                            length = ev.length.toLong(),
                            kills = ev.kills.toLong(),
                            boosting = false,
                        )
                    }
                    refreshLobbyPlayersSnapshot()
                    synchronized(respawnLock) { respawnQueue.addLast(ev) }
                }
            }
            "STATE" -> {
                val updated = parseStatePacket(parts) ?: return
                if (updated.userId != localUid) {
                    val incomingSeq = parts.getOrNull(16)?.toLongOrNull() ?: 0L
                    val prevSeq = lastRemoteSeq[updated.userId] ?: -1L
                    if (incomingSeq > 0L && incomingSeq < prevSeq) return
                    if (incomingSeq > 0L) lastRemoteSeq[updated.userId] = incomingSeq
                    playerMap[updated.userId] = updated
                    refreshLobbyPlayersSnapshot()
                }
            }
            "BOTS" -> {
                val payload = parts.getOrNull(1).orEmpty()
                val bots = if (payload.isBlank()) {
                    emptyList()
                } else {
                    payload.split(';').mapNotNull { entry ->
                        val f = entry.split(',')
                        if (f.size < 10) return@mapNotNull null
                        val uid = f[0]
                        RoomPlayer(
                            id = uid,
                            userId = uid,
                            roomId = "bluetooth",
                            visibility = "bluetooth",
                            displayName = f[1],
                            skinId = f[2],
                            eyeId = f.getOrNull(10)?.ifBlank { "classic_reptile" } ?: "classic_reptile",
                            accessoryId = f.getOrNull(11)?.ifBlank { "none" } ?: "none",
                            trailId = f.getOrNull(12)?.ifBlank { "standard_spark" } ?: "standard_spark",
                            activeSkill = f.getOrNull(13).orEmpty(),
                            ready = true,
                            posX = f[3].toDoubleOrNull() ?: 0.0,
                            posZ = f[4].toDoubleOrNull() ?: 0.0,
                            angle = f[5].toDoubleOrNull() ?: 0.0,
                            length = f[6].toLongOrNull() ?: 12L,
                            score = f[7].toLongOrNull() ?: 0L,
                            alive = f[8] == "1",
                            boosting = f[9] == "1",
                        )
                    }
                }
                _lobbyState.value = _lobbyState.value.copy(syncedBots = bots)
            }
            "LOOT" -> {
                // Support LOOT|eventId|x|z|count|x0,z0,x1,z1,... plus legacy LOOT|eventId|x|z|count and LOOT|x|z|count
                val hasEventId = parts.size >= 5
                val eventId = if (hasEventId) parts.getOrNull(1)?.toLongOrNull() ?: 0L else 0L
                val offset = if (hasEventId) 2 else 1
                val lx = parts.getOrNull(offset)?.toFloatOrNull() ?: return
                val lz = parts.getOrNull(offset + 1)?.toFloatOrNull() ?: return
                val count = parts.getOrNull(offset + 2)?.toIntOrNull()?.coerceIn(1, 26) ?: return
                val rawSpine = if (parts.size >= 6) parts[5] else ""
                val spineFloats = if (rawSpine.isNotBlank()) {
                    val tokens = rawSpine.split(',')
                    val usable = (tokens.size / 2) * 2
                    if (usable >= 4) {
                        val arr = FloatArray(usable.coerceAtMost(40))
                        var valid = true
                        for (i in arr.indices) {
                            val v = tokens[i].toFloatOrNull()
                            if (v == null || !v.isFinite()) {
                                valid = false
                                break
                            }
                            arr[i] = v
                        }
                        if (valid) arr else FloatArray(0)
                    } else FloatArray(0)
                } else FloatArray(0)
                val rawScale = if (parts.size >= 7) parts[6].toFloatOrNull() else null
                val lootScale = rawScale?.takeIf { it.isFinite() }?.coerceIn(0.72f, 1.85f) ?: 1.0f
                synchronized(lootLock) {
                    if (lootQueue.size < 48) lootQueue.addLast(BtLootDropEvent(lx, lz, count, eventId, spineFloats, lootScale))
                }
            }
            "BOSS" -> {
                val newBossUid = parts.getOrNull(1)?.takeIf { it.isNotBlank() } ?: return
                val defeatedName = parts.getOrNull(2).orEmpty().ifBlank { "BOSS" }
                val killerName = parts.getOrNull(3).orEmpty().ifBlank { "Player" }
                synchronized(bossLock) {
                    if (bossQueue.size < 16) bossQueue.addLast(BtBossTransferEvent(newBossUid, defeatedName, killerName))
                }
                if (_lobbyState.value.isHost) {
                    val relay = "BOSS|${clean(newBossUid)}|${clean(defeatedName)}|${clean(killerName)}"
                    hostPeers.values.forEach { target ->
                        if (target.key != peer.key) enqueueControl(target, relay)
                    }
                }
            }
            "PKP" -> {
                val payload = parts.getOrNull(1).orEmpty()
                val pickups = if (payload.isBlank()) {
                    emptyList()
                } else {
                    payload.split(';').mapNotNull { entry ->
                        val f = entry.split(',')
                        if (f.size < 6) return@mapNotNull null
                        SkillPickupSyncState(
                            id = f[0].toIntOrNull() ?: return@mapNotNull null,
                            skillId = f[1],
                            x = f[2].toFloatOrNull() ?: 0f,
                            z = f[3].toFloatOrNull() ?: 0f,
                            active = f[4] == "1",
                            epoch = f[5].toIntOrNull() ?: 0,
                        )
                    }
                }
                _lobbyState.value = _lobbyState.value.copy(syncedPickups = pickups)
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
                for ((uid, p) in playerMap) {
                    playerMap[uid] = p.copy(alive = true, score = 0L, kills = 0L, length = 12L, boosting = false)
                }
                _lobbyState.value = _lobbyState.value.copy(
                    status = "waiting",
                    countdownSec = null,
                    winnerUid = null,
                    winnerName = null,
                    players = playerMap.values.toList(),
                    syncedBots = emptyList(),
                    syncedPickups = emptyList(),
                )
            }
            "LEAVE" -> {
                val reason = parts.getOrNull(1)
                _errorEvents.value = if (reason == "busy") {
                    "Bluetooth match already in progress — wait for next round"
                } else {
                    "Bluetooth host closed the arena"
                }
                leaveSession()
            }
        }
    }

    override fun updateArenaSettings(arena: ArenaTheme, fillWithBots: Boolean, endlessMode: Boolean) {
        val state = _lobbyState.value
        if (!state.active || !state.isHost) return
        _lobbyState.value = state.copy(
            arenaId = arena.id,
            fillWithBots = fillWithBots,
            endlessMode = endlessMode,
        )
        broadcastFromHost("ARENA|${arena.id}|$fillWithBots|$endlessMode")
    }

    override fun toggleGuestReady(ready: Boolean) {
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

    override fun hostStartCountdownAndMatch() {
        val state = _lobbyState.value
        if (!state.active || !state.isHost) return
        if (state.status == "countdown" || state.status == "playing") return
        for ((uid, p) in playerMap) {
            playerMap[uid] = p.copy(alive = true, score = 0L, kills = 0L, length = 12L, boosting = false)
        }
        syncHostLobbyPlayersAndBroadcast()
        countdownJob?.cancel()
        countdownJob = scope.launch {
            for (c in 3 downTo 1) {
                if (!_lobbyState.value.active) return@launch
                _lobbyState.value = _lobbyState.value.copy(status = "countdown", countdownSec = c)
                broadcastFromHost("COUNTDOWN|$c")
                delay(850L)
            }
            if (!_lobbyState.value.active) return@launch
            synchronized(guestClaimLock) { guestClaimQueue.clear() }
            synchronized(respawnLock) { respawnQueue.clear() }
            synchronized(lootLock) { lootQueue.clear() }
            lastRemoteSeq.clear()
            localStateSeq = 0L
            val cur = _lobbyState.value
            _lobbyState.value = cur.copy(
                status = "playing",
                countdownSec = null,
                winnerUid = null,
                winnerName = null,
                syncedBots = emptyList(),
                syncedPickups = emptyList(),
            )
            broadcastFromHost("START|${cur.arenaId}|${cur.fillWithBots}|${cur.endlessMode}")
        }
    }

    override fun sendLiveState(
        posX: Float,
        posZ: Float,
        angle: Float,
        length: Int,
        score: Int,
        kills: Int,
        alive: Boolean,
        boosting: Boolean,
        activeSkill: String,
    ) {
        val state = _lobbyState.value
        if (!state.active || state.status != "playing") return
        val p = localProfileSnapshot ?: return
        val packet = buildString(140) {
            append("STATE|")
            append(clean(localUid)).append('|')
            appendFixed2(posX.toDouble()).append('|')
            appendFixed2(posZ.toDouble()).append('|')
            appendFixed3(angle.toDouble()).append('|')
            append(length).append('|')
            append(score).append('|')
            append(kills).append('|')
            append(alive).append('|')
            append(boosting).append('|')
            append(clean(p.equippedSkin)).append('|')
            append(clean(p.equippedEye)).append('|')
            append(clean(p.equippedAccessory)).append('|')
            append(clean(p.equippedTrail)).append('|')
            append(clean(p.displayName)).append('|')
            append(clean(activeSkill)).append('|')
            append(++localStateSeq)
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

    override fun sendHostBotStates(bots: List<RoomPlayer>) {
        val state = _lobbyState.value
        if (!state.active || !state.isHost || state.status != "playing" || hostPeers.isEmpty()) return
        val packet = buildString(bots.size * 64 + 8) {
            append("BOTS|")
            for (i in bots.indices) {
                if (i > 0) append(';')
                val b = bots[i]
                append(clean(b.userId)).append(',')
                append(clean(b.displayName)).append(',')
                append(clean(b.skinId)).append(',')
                appendFixed1(b.posX).append(',')
                appendFixed1(b.posZ).append(',')
                appendFixed2(b.angle).append(',')
                append(b.length).append(',')
                append(b.score).append(',')
                append(if (b.alive) '1' else '0').append(',')
                append(if (b.boosting) '1' else '0').append(',')
                append(clean(b.eyeId)).append(',')
                append(clean(b.accessoryId)).append(',')
                append(clean(b.trailId)).append(',')
                append(clean(b.activeSkill))
            }
        }
        hostPeers.values.forEach { peer ->
            enqueueState(peer, "_BOTS_", packet)
        }
    }

    override fun sendHostPickups(pickups: List<SkillPickupSyncState>) {
        val state = _lobbyState.value
        if (!state.active || !state.isHost || state.status != "playing" || hostPeers.isEmpty()) return
        val packet = buildString(pickups.size * 32 + 8) {
            append("PKP|")
            for (i in pickups.indices) {
                if (i > 0) append(';')
                val p = pickups[i]
                append(p.id).append(',')
                append(clean(p.skillId)).append(',')
                appendFixed1(p.x.toDouble()).append(',')
                appendFixed1(p.z.toDouble()).append(',')
                append(if (p.active) '1' else '0').append(',')
                append(p.epoch)
            }
        }
        hostPeers.values.forEach { peer ->
            enqueueState(peer, "_PKP_", packet)
        }
    }

    override fun sendGuestPickupClaim(pickupId: Int, epoch: Int) {
        val state = _lobbyState.value
        if (!state.active || state.isHost || state.status != "playing") return
        clientPeer?.let { peer ->
            enqueueControl(peer, "PKC|$pickupId|$epoch")
        }
    }

    override fun drainGuestPickupClaims(): List<Pair<Int, Int>> = synchronized(guestClaimLock) {
        if (guestClaimQueue.isEmpty()) return emptyList()
        val drained = ArrayList<Pair<Int, Int>>(guestClaimQueue.size)
        while (guestClaimQueue.isNotEmpty()) {
            drained.add(guestClaimQueue.removeFirst())
        }
        drained
    }

    override fun sendPlayerRespawn(
        uid: String,
        x: Float,
        z: Float,
        angle: Float,
        score: Int,
        length: Int,
        kills: Int,
        mass: Float,
    ) {
        val state = _lobbyState.value
        if (!state.active || state.status != "playing") return
        val pkt = buildString(96) {
            append("RSP|")
            append(clean(uid)).append('|')
            appendFixed2(x.toDouble()).append('|')
            appendFixed2(z.toDouble()).append('|')
            appendFixed3(angle.toDouble()).append('|')
            append(score).append('|')
            append(length).append('|')
            append(kills).append('|')
            appendFixed2(mass.toDouble())
        }
        if (state.isHost) {
            hostPeers.values.forEach { peer -> enqueueControl(peer, pkt) }
        } else {
            clientPeer?.let { peer -> enqueueControl(peer, pkt) }
        }
    }

    override fun drainRespawnEvents(): List<BtRespawnEvent> = synchronized(respawnLock) {
        if (respawnQueue.isEmpty()) return emptyList()
        val drained = ArrayList<BtRespawnEvent>(respawnQueue.size)
        while (respawnQueue.isNotEmpty()) {
            drained.add(respawnQueue.removeFirst())
        }
        drained
    }

    override fun sendLootDrop(
        x: Float,
        z: Float,
        coinCount: Int,
        eventId: Long,
        spinePoints: FloatArray,
        lootSizeScale: Float,
    ) {
        val state = _lobbyState.value
        if (!state.active || !state.isHost || state.status != "playing" || hostPeers.isEmpty()) return
        val maxFloats = spinePoints.size.coerceAtMost(40)
        val usableFloats = (maxFloats / 2) * 2
        val safeScale = lootSizeScale.coerceIn(0.72f, 1.85f)
        val pkt = buildString(64 + usableFloats * 6) {
            append("LOOT|")
            append(eventId).append('|')
            appendFixed1(x.toDouble()).append('|')
            appendFixed1(z.toDouble()).append('|')
            append(coinCount.coerceIn(1, 26))
            append('|')
            if (usableFloats >= 4) {
                for (i in 0 until usableFloats) {
                    if (i > 0) append(',')
                    appendFixed1(spinePoints[i].toDouble())
                }
            }
            append('|')
            appendFixed2(safeScale.toDouble())
        }
        hostPeers.values.forEach { peer -> enqueueControl(peer, pkt) }
    }

    override fun drainLootDropEvents(): List<BtLootDropEvent> = synchronized(lootLock) {
        if (lootQueue.isEmpty()) return emptyList()
        val drained = ArrayList<BtLootDropEvent>(lootQueue.size)
        while (lootQueue.isNotEmpty()) {
            drained.add(lootQueue.removeFirst())
        }
        drained
    }

    override fun sendBossTransfer(newBossUid: String, defeatedBossName: String, killerName: String) {
        val state = _lobbyState.value
        if (!state.active || state.status != "playing" || newBossUid.isBlank()) return
        val pkt = "BOSS|${clean(newBossUid)}|${clean(defeatedBossName)}|${clean(killerName)}"
        if (state.isHost) {
            hostPeers.values.forEach { peer -> enqueueControl(peer, pkt) }
        } else {
            clientPeer?.let { peer -> enqueueControl(peer, pkt) }
        }
    }

    override fun drainBossTransferEvents(): List<BtBossTransferEvent> = synchronized(bossLock) {
        if (bossQueue.isEmpty()) return emptyList()
        val drained = ArrayList<BtBossTransferEvent>(bossQueue.size)
        while (bossQueue.isNotEmpty()) {
            drained.add(bossQueue.removeFirst())
        }
        drained
    }

    override fun hostFinishMatch(winnerUid: String?, winnerName: String?) {
        val state = _lobbyState.value
        if (!state.active || !state.isHost) return
        _lobbyState.value = state.copy(status = "finished", winnerUid = winnerUid, winnerName = winnerName)
        broadcastFromHost("END|${clean(winnerUid ?: "")}|${clean(winnerName ?: "")}")
    }

    override fun resetToWaitingIfHost() {
        countdownJob?.cancel()
        countdownJob = null
        val state = _lobbyState.value
        if (!state.active) return
        synchronized(guestClaimLock) { guestClaimQueue.clear() }
        synchronized(respawnLock) { respawnQueue.clear() }
        synchronized(lootLock) { lootQueue.clear() }
        synchronized(bossLock) { bossQueue.clear() }
        lastRemoteSeq.clear()
        localStateSeq = 0L
        for ((uid, p) in playerMap) {
            playerMap[uid] = p.copy(alive = true, score = 0L, kills = 0L, length = 12L, boosting = false)
        }
        _lobbyState.value = state.copy(
            status = "waiting",
            countdownSec = null,
            winnerUid = null,
            winnerName = null,
            players = playerMap.values.toList(),
            syncedBots = emptyList(),
            syncedPickups = emptyList(),
        )
        if (state.isHost) {
            broadcastFromHost("RESET")
            syncHostLobbyPlayersAndBroadcast()
        }
    }

    override fun localSessionUid(): String = localUid

    override fun clearError() {
        _errorEvents.value = null
    }

    override fun leaveSession() {
        userRequestedLeave = true
        stopDiscovery()
        countdownJob?.cancel()
        countdownJob = null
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
        lastRemoteSeq.clear()
        synchronized(guestClaimLock) { guestClaimQueue.clear() }
        synchronized(respawnLock) { respawnQueue.clear() }
        synchronized(lootLock) { lootQueue.clear() }
        _isConnecting.value = false
        _lobbyState.value = BluetoothLobbyState()
    }

    override fun release() {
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
        synchronized(guestClaimLock) { guestClaimQueue.clear() }
        synchronized(respawnLock) { respawnQueue.clear() }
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
                clean(p.avatarId),
            ).joinToString(",")
        }
        broadcastFromHost("PLAYERS|${clean(state.hostId)}|${clean(state.arenaId)}|${state.fillWithBots}|$encoded|${state.endlessMode}")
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

    private fun startPeerHeartbeat(peer: PeerConnection) {
        peer.heartbeatJob?.cancel()
        peer.heartbeatJob = scope.launch {
            while (isActive && peer.socket.isConnected) {
                delay(4000L)
                if (!peer.socket.isConnected) break
                enqueueControl(peer, "PING")
            }
        }
    }

    private fun closePeerSync(peer: PeerConnection) {
        peer.heartbeatJob?.cancel()
        peer.writerJob?.cancel()
        peer.controlQueue.close()
        peer.wakeSignal.close()
        try {
            peer.socket.close()
        } catch (_: IOException) {
        }
    }

    private fun formatStatePacket(p: RoomPlayer): String = buildString {
        append("STATE|")
        append(clean(p.userId)).append('|')
        append(String.format(java.util.Locale.US, "%.2f", p.posX)).append('|')
        append(String.format(java.util.Locale.US, "%.2f", p.posZ)).append('|')
        append(String.format(java.util.Locale.US, "%.3f", p.angle)).append('|')
        append(p.length).append('|')
        append(p.score).append('|')
        append(p.kills).append('|')
        append(p.alive).append('|')
        append(p.boosting).append('|')
        append(clean(p.skinId)).append('|')
        append(clean(p.eyeId)).append('|')
        append(clean(p.accessoryId)).append('|')
        append(clean(p.trailId)).append('|')
        append(clean(p.displayName)).append('|')
        append(clean(p.activeSkill))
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
            activeSkill = parts.getOrNull(15).orEmpty(),
            ready = true,
        )
    }

    private fun parseRespawnPacket(parts: List<String>): BtRespawnEvent? {
        if (parts.size < 9) return null
        val uid = parts[1].takeIf { it.isNotBlank() } ?: return null
        return BtRespawnEvent(
            uid = uid,
            x = parts[2].toFloatOrNull() ?: 0f,
            z = parts[3].toFloatOrNull() ?: 0f,
            angle = parts[4].toFloatOrNull() ?: 0f,
            score = parts[5].toIntOrNull() ?: 0,
            length = parts[6].toIntOrNull() ?: 12,
            kills = parts[7].toIntOrNull() ?: 0,
            mass = parts[8].toFloatOrNull() ?: 5f,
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
            avatarId = profile.equippedAvatar,
            ready = ready,
            alive = true,
            posX = cos(ang) * r,
            posZ = sin(ang) * r,
            angle = ang + Math.PI,
        )
    }

    private fun registerReceiverIfNeeded() {
        if (receiverRegistered) return
        runCatching {
            val filter = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_FOUND)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            }
            ContextCompat.registerReceiver(appContext, discoveryReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
            receiverRegistered = true
        }.onFailure { e ->
            Log.w(TAG, "Unable to register Bluetooth discovery receiver", e)
        }
    }

    private fun StringBuilder.appendFixed1(v: Double): StringBuilder {
        val scaled = (v * 10.0).roundToInt()
        if (scaled < 0) append('-')
        val absVal = abs(scaled)
        append(absVal / 10).append('.').append(absVal % 10)
        return this
    }

    private fun StringBuilder.appendFixed2(v: Double): StringBuilder {
        val scaled = (v * 100.0).roundToInt()
        if (scaled < 0) append('-')
        val absVal = abs(scaled)
        append(absVal / 100).append('.')
        val frac = absVal % 100
        if (frac < 10) append('0')
        append(frac)
        return this
    }

    private fun StringBuilder.appendFixed3(v: Double): StringBuilder {
        val scaled = (v * 1000.0).roundToInt()
        if (scaled < 0) append('-')
        val absVal = abs(scaled)
        append(absVal / 1000).append('.')
        val frac = absVal % 1000
        if (frac < 100) append('0')
        if (frac < 10) append('0')
        append(frac)
        return this
    }

    private fun clean(s: String): String =
        s.replace('|', ' ').replace(';', ' ').replace(',', ' ').replace('\n', ' ').replace('\r', ' ').trim()

    companion object {
        private const val TAG = "BluetoothMP"
        private const val SERVICE_NAME = "VenomBT"
        val SERVICE_UUID: UUID = UUID.fromString("8e2c4b90-6f7a-4d1c-9e3b-5a1f7c8d2041")
    }
}
