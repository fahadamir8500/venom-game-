package com.example.viewmodel

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.SoundEngine
import com.example.data.BluetoothController
import com.example.data.BluetoothLobbyState
import com.example.data.BluetoothMultiplayerManager
import com.example.data.BtDeviceItem
import com.example.data.LocalPlayerRepository
import com.example.data.MultiplayerRepository
import com.example.data.PlayerRepository
import com.example.data.SettingsRepository
import com.example.data.SettingsStore
import com.example.engine.ArenaHudSnapshot
import com.example.engine.ArenaSimulation
import com.example.engine.GameSoundCallbacks
import com.example.engine.MatchResultSummary
import com.example.model.AiDifficulty
import com.example.model.AppSettings
import com.example.model.ArenaTheme
import com.example.model.GameMode
import com.example.model.GraphicsQuality
import com.example.model.LeaderboardEntry
import com.example.model.MultiplayerRoom
import com.example.model.RoomPlayer
import com.example.model.SkillCatalog
import com.example.model.SkillType
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.render.ArenaGLRenderer
import com.example.render.RenderSceneMode
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class AppScreen {
    MAIN_MENU,
    PLAYING,
    SHOP,
    SKILLS,
    MULTIPLAYER,
    PROFILE_LEADERBOARD,
    SETTINGS,
}

@OptIn(ExperimentalCoroutinesApi::class)
class GameViewModel(
    private val localPlayerRepository: LocalPlayerRepository,
    private val bluetoothManager: BluetoothController,
    private val settingsRepository: SettingsStore,
) : ViewModel() {

    constructor(
        localPlayerRepository: LocalPlayerRepository,
        bluetoothManager: BluetoothMultiplayerManager,
        settingsRepository: SettingsRepository,
    ) : this(
        localPlayerRepository = localPlayerRepository,
        bluetoothManager = bluetoothManager as BluetoothController,
        settingsRepository = settingsRepository as SettingsStore,
    )

    val simulation = ArenaSimulation()
    val renderer = ArenaGLRenderer(simulation)
    val soundEngine = SoundEngine()

    private val _currentScreen = MutableStateFlow(AppScreen.MAIN_MENU)
    val currentScreen: StateFlow<AppScreen> = _currentScreen.asStateFlow()

    private val _shopInitialTab = MutableStateFlow(0)
    val shopInitialTab: StateFlow<Int> = _shopInitialTab.asStateFlow()

    private val _selectedMode = MutableStateFlow(GameMode.CLASSIC_SURVIVAL)
    val selectedMode: StateFlow<GameMode> = _selectedMode.asStateFlow()

    private val _selectedArena = MutableStateFlow(ArenaTheme.CLASSIC_DARK)
    val selectedArena: StateFlow<ArenaTheme> = _selectedArena.asStateFlow()

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    private val _hudSnapshot = MutableStateFlow(ArenaHudSnapshot())
    val hudSnapshot: StateFlow<ArenaHudSnapshot> = _hudSnapshot.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    // Optional Google Cloud session (never blocks offline play)
    private val _onlineUserId = MutableStateFlow<String?>(null)
    val onlineUserId: StateFlow<String?> = _onlineUserId.asStateFlow()

    private var onlinePlayerRepo: PlayerRepository? = null
    private var onlineMultiplayerRepo: MultiplayerRepository? = null
    private val onlineRepoTrigger = MutableStateFlow(0)

    // Online multiplayer state
    private val _activeRoomCode = MutableStateFlow<String?>(null)
    val activeRoomCode: StateFlow<String?> = _activeRoomCode.asStateFlow()

    private val _countdownSeconds = MutableStateFlow<Int?>(null)
    val countdownSeconds: StateFlow<Int?> = _countdownSeconds.asStateFlow()

    private val _multiplayerBusy = MutableStateFlow(false)
    val multiplayerBusy: StateFlow<Boolean> = _multiplayerBusy.asStateFlow()

    private val _pendingInviteRoomCode = MutableStateFlow<String?>(null)
    val pendingInviteRoomCode: StateFlow<String?> = _pendingInviteRoomCode.asStateFlow()

    // Bluetooth multiplayer state
    val btLobbyState: StateFlow<BluetoothLobbyState> = bluetoothManager.lobbyState
    val btPairedDevices: StateFlow<List<BtDeviceItem>> = bluetoothManager.pairedDevices
    val btDiscoveredDevices: StateFlow<List<BtDeviceItem>> = bluetoothManager.discoveredDevices
    val btIsScanning: StateFlow<Boolean> = bluetoothManager.isScanning
    val btIsConnecting: StateFlow<Boolean> = bluetoothManager.isConnecting
    private val _btEnabledState = MutableStateFlow(bluetoothManager.isBluetoothEnabled())
    val btEnabledState: StateFlow<Boolean> = _btEnabledState.asStateFlow()
    private val _btHasPermissionsState = MutableStateFlow(bluetoothManager.hasRequiredPermissions())
    val btHasPermissionsState: StateFlow<Boolean> = _btHasPermissionsState.asStateFlow()

    private val liveMusicVolumeOverride = MutableStateFlow<Float?>(null)
    private val liveSfxVolumeOverride = MutableStateFlow<Float?>(null)
    private val liveSkillLevelsOverride = MutableStateFlow<Map<SkillType, Int>?>(null)

    val settings: StateFlow<AppSettings> = combine(
        settingsRepository.settingsFlow,
        liveMusicVolumeOverride,
        liveSfxVolumeOverride,
        liveSkillLevelsOverride,
    ) { stored, musicOverride, sfxOverride, skillOverride ->
        stored.copy(
            musicVolume = musicOverride ?: stored.musicVolume,
            sfxVolume = sfxOverride ?: stored.sfxVolume,
            skillLevels = skillOverride ?: stored.skillLevels,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    // Offline-first Room profile (always ready immediately without network)
    val profileState: StateFlow<UiState<UserProfile?>> = localPlayerRepository.observeProfile()
        .map<UserProfile, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Local profile observe failed", error)
            emit(UiState.Success(UserProfile(userId = "local_player", displayName = "ViperPlayer")))
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, UiState.Success(UserProfile(userId = "local_player", displayName = "ViperPlayer")))

    val localLeaderboardState: StateFlow<UiState<List<LeaderboardEntry>>> =
        localPlayerRepository.observeOfflineLeaderboard()
            .map<List<LeaderboardEntry>, UiState<List<LeaderboardEntry>>> { UiState.Success(it) }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(UiState.Error(error.message ?: "Failed to load local leaderboard"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val leaderboardState: StateFlow<UiState<List<LeaderboardEntry>>> = onlineRepoTrigger
        .flatMapLatest {
            val repo = onlinePlayerRepo
            if (repo == null || _onlineUserId.value == null) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repo.observeGlobalLeaderboard()
                    .map<List<LeaderboardEntry>, UiState<List<LeaderboardEntry>>> { UiState.Success(it) }
                    .catch { error ->
                        val fsError = unwrapFirestoreError(error)
                        if (fsError == null && error is CancellationException) throw error
                        val root = fsError ?: error
                        Log.w(TAG, "Global leaderboard observe failed", root)
                        emit(UiState.Error(root.message ?: "Offline — unable to load global leaderboard"))
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Success(emptyList()))

    val publicRoomsState: StateFlow<UiState<List<MultiplayerRoom>>> = onlineRepoTrigger
        .flatMapLatest {
            val repo = onlineMultiplayerRepo
            if (repo == null || _onlineUserId.value == null) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repo.observePublicWaitingRooms()
                    .map<List<MultiplayerRoom>, UiState<List<MultiplayerRoom>>> { UiState.Success(it) }
                    .catch { error ->
                        val fsError = unwrapFirestoreError(error)
                        if (fsError == null && error is CancellationException) throw error
                        val root = fsError ?: error
                        Log.w(TAG, "Public rooms observe failed", root)
                        emit(UiState.Error(root.message ?: "Offline — unable to load online rooms"))
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Success(emptyList()))

    val activeRoomState: StateFlow<MultiplayerRoom?> = _activeRoomCode
        .flatMapLatest { code ->
            val repo = onlineMultiplayerRepo
            if (code == null || repo == null) flowOf(null)
            else repo.observeRoom(code).catch { error ->
                val fsError = unwrapFirestoreError(error)
                if (fsError == null && error is CancellationException) throw error
                emit(null)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val roomPlayersState: StateFlow<List<RoomPlayer>> = activeRoomState
        .flatMapLatest { room ->
            val repo = onlineMultiplayerRepo
            val uid = _onlineUserId.value
            if (room == null || repo == null || uid == null) flowOf(emptyList())
            else repo.observeRoomPlayers(room.roomCode, room.visibility, uid)
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    emit(emptyList())
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private var hudPollingJob: Job? = null
    private var mpSyncJob: Job? = null
    private var btSyncJob: Job? = null
    private var onlineCountdownJob: Job? = null
    private var musicPersistJob: Job? = null
    private var sfxPersistJob: Job? = null
    private var matchResultRecorded = false
    private var lastSyncedMemberCount = 0
    private var launchedMultiplayerMatchCode: String? = null
    private var observedActiveRoomCode: String? = null
    private var launchedBluetoothMatch = false
    private var dailyRewardInFlight = false
    private var shopActionInFlight = false

    init {
        simulation.soundCallbacks = object : GameSoundCallbacks {
            override fun onEatFood(isRare: Boolean) = soundEngine.playEatFood(isRare)
            override fun onCoinPickup() = soundEngine.playCoinPickup()
            override fun onElimination(isPlayer: Boolean) = soundEngine.playElimination(isPlayer)
            override fun onVictory() = soundEngine.playVictory()
            override fun onBossIntro() = soundEngine.playBossIntro()
            override fun onSkillPickedUp(skill: SkillType) = soundEngine.playSkillPickup(skill)
            override fun onSkillActivated(skill: SkillType) = soundEngine.playSkillActivated(skill)
            override fun onShieldBreak() = soundEngine.playShieldBreak()
        }

        viewModelScope.launch {
            runCatching {
                localPlayerRepository.ensureInitialized("ViperPlayer")
            }
        }

        viewModelScope.launch {
            settings.collect { cfg ->
                soundEngine.musicVolume = cfg.musicVolume
                soundEngine.sfxVolume = cfg.sfxVolume
                renderer.quality = cfg.graphicsQuality
                simulation.playerSkillLevels = cfg.skillLevels
            }
        }

        viewModelScope.launch {
            profileState.collect { st ->
                if (st is UiState.Success && st.data != null && _currentScreen.value != AppScreen.SHOP) {
                    val p = st.data
                    renderer.previewSkinId = p.equippedSkin
                    renderer.previewEyeId = p.equippedEye
                    renderer.previewAccessoryId = p.equippedAccessory
                    renderer.previewTrailId = p.equippedTrail
                }
            }
        }

        // Online room lifecycle
        viewModelScope.launch {
            activeRoomState.collect { room ->
                val uid = _onlineUserId.value
                if (room == null || uid == null) {
                    if (room == null &&
                        observedActiveRoomCode != null &&
                        observedActiveRoomCode == _activeRoomCode.value &&
                        !_multiplayerBusy.value &&
                        _currentScreen.value == AppScreen.MULTIPLAYER
                    ) {
                        _activeRoomCode.value = null
                        _countdownSeconds.value = null
                        _statusMessage.value = "Room was closed by host"
                    }
                    if (room == null) {
                        observedActiveRoomCode = null
                    }
                    launchedMultiplayerMatchCode = null
                    lastSyncedMemberCount = 0
                    return@collect
                }
                observedActiveRoomCode = room.roomCode
                if (room.memberUids.size != lastSyncedMemberCount && uid in room.memberUids) {
                    lastSyncedMemberCount = room.memberUids.size
                    withTimeoutOrNull(1400L) {
                        onlineMultiplayerRepo?.syncPlayerMembership(room)
                    }
                }
                when (room.status) {
                    "waiting" -> {
                        onlineCountdownJob?.cancel()
                        onlineCountdownJob = null
                        _countdownSeconds.value = null
                        launchedMultiplayerMatchCode = null
                    }
                    "countdown" -> {
                        if (_countdownSeconds.value == null && onlineCountdownJob?.isActive != true) {
                            runMultiplayerCountdown(room)
                        }
                    }
                    "playing" -> {
                        onlineCountdownJob?.cancel()
                        onlineCountdownJob = null
                        _countdownSeconds.value = null
                        val localPlayer = roomPlayersState.value.firstOrNull { it.userId == uid }
                        val alreadyEliminated = localPlayer != null && !localPlayer.alive
                        if (alreadyEliminated && _currentScreen.value == AppScreen.MULTIPLAYER) {
                            _activeRoomCode.value = null
                            _statusMessage.value = "You were already eliminated from that match"
                        } else if (launchedMultiplayerMatchCode != room.roomCode &&
                            _currentScreen.value == AppScreen.MULTIPLAYER &&
                            !alreadyEliminated
                        ) {
                            launchedMultiplayerMatchCode = room.roomCode
                            launchOnlineMultiplayerMatch(room, uid)
                        }
                    }
                    "finished" -> {
                        onlineCountdownJob?.cancel()
                        onlineCountdownJob = null
                        if (_currentScreen.value == AppScreen.PLAYING &&
                            _selectedMode.value != GameMode.BLUETOOTH_MULTIPLAYER &&
                            !simulation.matchEnded &&
                            !simulation.isEndlessActive
                        ) {
                            simulation.forceFinishMultiplayer(room.winnerUid, room.winnerName)
                        }
                    }
                }
            }
        }

        viewModelScope.launch {
            roomPlayersState.collect { players ->
                val uid = _onlineUserId.value ?: return@collect
                if (_currentScreen.value == AppScreen.PLAYING &&
                    (_selectedMode.value == GameMode.MULTIPLAYER_BATTLE || _selectedMode.value == GameMode.PRIVATE_ROOM)
                ) {
                    simulation.syncRemotePlayers(uid, players)
                }
            }
        }

        // Bluetooth multiplayer lifecycle
        viewModelScope.launch {
            bluetoothManager.errorEvents.collect { msg ->
                if (msg != null) {
                    _statusMessage.value = msg
                    bluetoothManager.clearError()
                }
            }
        }

        viewModelScope.launch {
            btLobbyState.collect { bt ->
                if (!bt.active) {
                    launchedBluetoothMatch = false
                    return@collect
                }
                when (bt.status) {
                    "playing" -> {
                        if (!launchedBluetoothMatch && _currentScreen.value == AppScreen.MULTIPLAYER) {
                            launchedBluetoothMatch = true
                            launchBluetoothMatch(bt)
                        } else if (_currentScreen.value == AppScreen.PLAYING && _selectedMode.value == GameMode.BLUETOOTH_MULTIPLAYER) {
                            simulation.syncRemotePlayers(bluetoothManager.localSessionUid(), bt.players)
                            bluetoothManager.drainRespawnEvents().forEach { ev ->
                                simulation.applyRemotePlayerRespawn(
                                    uid = ev.uid,
                                    x = ev.x,
                                    z = ev.z,
                                    angle = ev.angle,
                                    score = ev.score,
                                    length = ev.length,
                                    kills = ev.kills,
                                    mass = ev.mass,
                                )
                            }
                            if (bt.isHost) {
                                bluetoothManager.drainGuestPickupClaims().forEach { (id, epoch) ->
                                    simulation.applyHostPickupClaim(id, epoch)
                                }
                            } else {
                                simulation.syncRemoteBots(bt.syncedBots)
                                if (bt.syncedPickups.isNotEmpty()) {
                                    simulation.syncRemotePickups(bt.syncedPickups)
                                }
                            }
                        }
                    }
                    "finished" -> {
                        if (_currentScreen.value == AppScreen.PLAYING &&
                            _selectedMode.value == GameMode.BLUETOOTH_MULTIPLAYER &&
                            !simulation.matchEnded &&
                            !simulation.isEndlessActive
                        ) {
                            simulation.forceFinishMultiplayer(bt.winnerUid, bt.winnerName)
                        }
                    }
                    "waiting" -> {
                        launchedBluetoothMatch = false
                    }
                }
            }
        }

        soundEngine.startMusic()
    }

    fun bindOnlineSession(userId: String?, displayName: String?, db: FirebaseFirestore?) {
        if (_onlineUserId.value == userId) return
        _onlineUserId.value = userId
        if (userId != null && db != null) {
            val pRepo = PlayerRepository(db)
            val mRepo = MultiplayerRepository(db)
            onlinePlayerRepo = pRepo
            onlineMultiplayerRepo = mRepo
            onlineRepoTrigger.value += 1
            viewModelScope.launch {
                pRepo.ensureProfileInitialized(displayName ?: "ViperPlayer")
                    .onSuccess { cloudProfile ->
                        localPlayerRepository.mergeCloudProfile(cloudProfile)
                    }
                    .onFailure {
                        Log.d(TAG, "Cloud sync deferred (offline)")
                    }
            }
        } else {
            onlinePlayerRepo = null
            onlineMultiplayerRepo = null
            _activeRoomCode.value = null
            onlineRepoTrigger.value += 1
        }
    }

    fun selectMode(mode: GameMode) {
        soundEngine.playButtonTap()
        _selectedMode.value = mode
    }

    fun selectArena(arena: ArenaTheme) {
        soundEngine.playButtonTap()
        _selectedArena.value = arena
        if (_currentScreen.value == AppScreen.MAIN_MENU && simulation.isShowcaseMode) {
            simulation.startShowcase(arena)
        }
    }

    fun openShop(tabIndex: Int = 0) {
        _shopInitialTab.value = tabIndex.coerceIn(0, 3)
        openScreen(AppScreen.SHOP)
    }

    fun openScreen(screen: AppScreen) {
        soundEngine.playButtonTap()
        _currentScreen.value = screen
        when (screen) {
            AppScreen.SHOP -> {
                resetPreviewToEquipped()
                renderer.sceneMode = RenderSceneMode.SHOP_PREVIEW
            }
            AppScreen.SKILLS -> {
                resetPreviewToEquipped()
                renderer.sceneMode = RenderSceneMode.SKILL_PREVIEW
            }
            AppScreen.MAIN_MENU -> {
                resetPreviewToEquipped()
                renderer.sceneMode = RenderSceneMode.ARENA
                if (!simulation.isShowcaseMode) {
                    simulation.startShowcase(_selectedArena.value)
                    renderer.requestCameraSnap()
                }
            }
            AppScreen.MULTIPLAYER -> {
                renderer.sceneMode = RenderSceneMode.ARENA
                refreshBluetoothStatus()
                bluetoothManager.refreshPairedDevices()
            }
            AppScreen.PLAYING -> renderer.sceneMode = RenderSceneMode.ARENA
            else -> renderer.sceneMode = RenderSceneMode.ARENA
        }
    }

    fun navigateToMenu() {
        soundEngine.playButtonTap()
        soundEngine.setBoostActive(false)
        soundEngine.setBossWarningIntensity(0f)
        soundEngine.setMatchIntensity(false)
        val wasPlaying = _currentScreen.value == AppScreen.PLAYING
        stopGameLoops()
        _isPaused.value = false
        simulation.isPaused = false
        simulation.boostInputHeld = false
        simulation.steerAngleInput = null
        if (_selectedMode.value == GameMode.BLUETOOTH_MULTIPLAYER) {
            bluetoothManager.resetToWaitingIfHost()
        } else if (wasPlaying && _activeRoomCode.value != null) {
            leaveActiveRoom()
        }
        resetPreviewToEquipped()
        _currentScreen.value = AppScreen.MAIN_MENU
        renderer.sceneMode = RenderSceneMode.ARENA
        simulation.startShowcase(_selectedArena.value)
        renderer.requestCameraSnap()
    }

    fun startSinglePlayerGame() {
        // Prevent double-tap from resetting a single-player match that just launched
        if (_currentScreen.value == AppScreen.PLAYING && !simulation.matchEnded) return
        val mode = _selectedMode.value
        if (mode.isMultiplayer) {
            openScreen(AppScreen.MULTIPLAYER)
            return
        }
        launchSinglePlayerMatch()
    }

    private fun launchSinglePlayerMatch() {
        val mode = _selectedMode.value
        if (mode.isMultiplayer) {
            openScreen(AppScreen.MULTIPLAYER)
            return
        }
        soundEngine.playMatchStart()
        val profile = (profileState.value as? UiState.Success)?.data ?: UserProfile(
            userId = "local_player",
            displayName = "ViperPlayer",
        )
        val cfg = settings.value
        matchResultRecorded = false
        _isPaused.value = false
        simulation.isPaused = false
        simulation.boostInputHeld = false
        simulation.steerAngleInput = null
        soundEngine.setBoostActive(false)
        soundEngine.setMatchIntensity(true)
        simulation.playerSkillLevels = cfg.skillLevels
        renderer.sceneMode = RenderSceneMode.ARENA
        simulation.startMatch(
            mode = mode,
            theme = _selectedArena.value,
            difficulty = cfg.aiDifficulty,
            playerUid = profile.userId,
            playerName = profile.displayName,
            skinId = profile.equippedSkin,
            eyeId = profile.equippedEye,
            accessoryId = profile.equippedAccessory,
            trailId = profile.equippedTrail,
        )
        _hudSnapshot.value = simulation.buildHudSnapshot()
        renderer.requestCameraSnap()
        _currentScreen.value = AppScreen.PLAYING
        startHudLoop(onlineRoomCode = null, isBluetooth = false)
    }

    private fun launchOnlineMultiplayerMatch(room: MultiplayerRoom, uid: String) {
        val profile = (profileState.value as? UiState.Success)?.data ?: UserProfile(
            userId = uid,
            displayName = "ViperPlayer",
        )
        val mode = if (room.mode == "private_room") GameMode.PRIVATE_ROOM else GameMode.MULTIPLAYER_BATTLE
        val theme = ArenaTheme.fromId(room.arenaId)
        _selectedMode.value = mode
        _selectedArena.value = theme
        matchResultRecorded = false
        _isPaused.value = false
        soundEngine.playMatchStart()
        soundEngine.setMatchIntensity(true)
        simulation.playerSkillLevels = settings.value.skillLevels
        renderer.sceneMode = RenderSceneMode.ARENA
        simulation.startMatch(
            mode = mode,
            theme = theme,
            difficulty = settings.value.aiDifficulty,
            playerUid = uid,
            playerName = profile.displayName,
            skinId = profile.equippedSkin,
            eyeId = profile.equippedEye,
            accessoryId = profile.equippedAccessory,
            trailId = profile.equippedTrail,
            remotePlayers = roomPlayersState.value,
            matchSeed = room.roomCode.hashCode().toLong(),
            privateEndlessMode = mode == GameMode.PRIVATE_ROOM && room.matchDurationSec <= 0L,
            onlineEndlessMode = mode == GameMode.MULTIPLAYER_BATTLE && room.matchDurationSec <= 0L,
        )
        _hudSnapshot.value = simulation.buildHudSnapshot()
        renderer.requestCameraSnap()
        _currentScreen.value = AppScreen.PLAYING
        startHudLoop(onlineRoomCode = room.roomCode, isBluetooth = false)
    }

    private fun launchBluetoothMatch(bt: BluetoothLobbyState) {
        val profile = (profileState.value as? UiState.Success)?.data ?: UserProfile(
            userId = bluetoothManager.localSessionUid(),
            displayName = "ViperPlayer",
        )
        val theme = ArenaTheme.fromId(bt.arenaId)
        _selectedMode.value = GameMode.BLUETOOTH_MULTIPLAYER
        _selectedArena.value = theme
        matchResultRecorded = false
        _isPaused.value = false
        soundEngine.playMatchStart()
        soundEngine.setMatchIntensity(true)
        simulation.playerSkillLevels = settings.value.skillLevels
        renderer.sceneMode = RenderSceneMode.ARENA
        simulation.startMatch(
            mode = GameMode.BLUETOOTH_MULTIPLAYER,
            theme = theme,
            difficulty = settings.value.aiDifficulty,
            playerUid = bluetoothManager.localSessionUid(),
            playerName = profile.displayName,
            skinId = profile.equippedSkin,
            eyeId = profile.equippedEye,
            accessoryId = profile.equippedAccessory,
            trailId = profile.equippedTrail,
            remotePlayers = bt.players,
            fillWithBots = bt.fillWithBots,
            spawnBotsLocally = bt.isHost,
            btEndlessMode = bt.endlessMode,
        )
        _hudSnapshot.value = simulation.buildHudSnapshot()
        renderer.requestCameraSnap()
        _currentScreen.value = AppScreen.PLAYING
        startHudLoop(onlineRoomCode = null, isBluetooth = true)
    }

    private fun startHudLoop(onlineRoomCode: String?, isBluetooth: Boolean) {
        stopGameLoops()
        hudPollingJob = viewModelScope.launch {
            var settledMatchUi = false
            var wasPaused = false
            while (isActive) {
                val pausedNow = _isPaused.value
                val endedNow = simulation.matchEnded && matchResultRecorded
                if (pausedNow && wasPaused && !endedNow) {
                    delay(120L)
                    continue
                }
                if (endedNow && settledMatchUi) {
                    delay(140L)
                    continue
                }
                wasPaused = pausedNow
                val snap = simulation.buildHudSnapshot()
                _hudSnapshot.value = snap
                soundEngine.setBoostActive(
                    snap.isBoosting && snap.playerAlive && !snap.isSpectating && !pausedNow && snap.matchResult == null
                )
                val bossWarnIntensity = if (
                    pausedNow || !snap.playerAlive || snap.isSpectating || snap.matchResult != null ||
                    !snap.bossAlive || snap.nearestBossDist > 44f
                ) {
                    0f
                } else {
                    ((44f - snap.nearestBossDist) / 36f).coerceIn(0f, 1f)
                }
                soundEngine.setBossWarningIntensity(bossWarnIntensity)
                val result = snap.matchResult
                if (result != null && !matchResultRecorded) {
                    matchResultRecorded = true
                    settledMatchUi = true
                    soundEngine.setBoostActive(false)
                    soundEngine.setBossWarningIntensity(0f)
                    soundEngine.setMatchIntensity(false)
                    onMatchCompleted(result, onlineRoomCode, isBluetooth)
                } else if (endedNow) {
                    settledMatchUi = true
                }
                delay(if (pausedNow || endedNow) 120L else 33L)
            }
        }
        if (onlineRoomCode != null) {
            mpSyncJob = viewModelScope.launch {
                val initialSnap = _hudSnapshot.value
                withTimeoutOrNull(1400L) {
                    onlineMultiplayerRepo?.resetPlayerForMatchStart(
                        roomCode = onlineRoomCode,
                        posX = initialSnap.playerPosX.toDouble(),
                        posZ = initialSnap.playerPosZ.toDouble(),
                        angle = initialSnap.playerAngle.toDouble(),
                    )
                }
                var sentDeathState = false
                while (isActive && !simulation.matchEnded) {
                    val snap = _hudSnapshot.value
                    val aliveNow = snap.playerAlive && !simulation.isSpectating
                    if (aliveNow) {
                        sentDeathState = false
                        val baseTrail = (profileState.value as? UiState.Success)?.data?.equippedTrail ?: "standard_spark"
                        runCatching {
                            withTimeoutOrNull(1400L) {
                                onlineMultiplayerRepo?.updateLivePlayerState(
                                    roomCode = onlineRoomCode,
                                    posX = snap.playerPosX.toDouble(),
                                    posZ = snap.playerPosZ.toDouble(),
                                    angle = snap.playerAngle.toDouble(),
                                    length = snap.length,
                                    score = snap.score,
                                    kills = snap.kills,
                                    alive = true,
                                    boosting = snap.isBoosting,
                                    trailId = baseTrail,
                                    activeSkill = snap.activeSkillId,
                                    pickupClaim = snap.lastPickupClaimToken,
                                )
                            }
                        }
                        delay(85L)
                    } else {
                        if (!sentDeathState) {
                            sentDeathState = true
                            val baseTrail = (profileState.value as? UiState.Success)?.data?.equippedTrail ?: "standard_spark"
                            runCatching {
                                withTimeoutOrNull(1400L) {
                                    onlineMultiplayerRepo?.updateLivePlayerState(
                                        roomCode = onlineRoomCode,
                                        posX = snap.playerPosX.toDouble(),
                                        posZ = snap.playerPosZ.toDouble(),
                                        angle = snap.playerAngle.toDouble(),
                                        length = snap.length,
                                        score = snap.score,
                                        kills = snap.kills,
                                        alive = false,
                                        boosting = false,
                                        trailId = baseTrail,
                                        activeSkill = "",
                                        pickupClaim = snap.lastPickupClaimToken,
                                    )
                                }
                            }
                        }
                        if (!simulation.isEndlessActive) break
                        delay(250L)
                    }
                }
                // Send final elimination snapshot once if not already sent
                if (!sentDeathState) {
                    val finalSnap = simulation.buildHudSnapshot()
                    val baseTrail = (profileState.value as? UiState.Success)?.data?.equippedTrail ?: "standard_spark"
                    runCatching {
                        withTimeoutOrNull(1400L) {
                            onlineMultiplayerRepo?.updateLivePlayerState(
                                roomCode = onlineRoomCode,
                                posX = finalSnap.playerPosX.toDouble(),
                                posZ = finalSnap.playerPosZ.toDouble(),
                                angle = finalSnap.playerAngle.toDouble(),
                                length = finalSnap.length,
                                score = finalSnap.score,
                                kills = finalSnap.kills,
                                alive = finalSnap.playerAlive,
                                boosting = false,
                                trailId = baseTrail,
                                activeSkill = "",
                                pickupClaim = finalSnap.lastPickupClaimToken,
                            )
                        }
                    }
                }
            }
        }
        if (isBluetooth) {
            btSyncJob = viewModelScope.launch {
                val isHost = btLobbyState.value.isHost
                var sentFinalDeath = false
                var lastSentBtClaim = ""
                var tick = 0
                while (isActive && !simulation.matchEnded) {
                    val snap = _hudSnapshot.value
                    if (snap.playerAlive) {
                        if (sentFinalDeath) {
                            sentFinalDeath = false
                        }
                        bluetoothManager.sendLiveState(
                            posX = snap.playerPosX,
                            posZ = snap.playerPosZ,
                            angle = snap.playerAngle,
                            length = snap.length,
                            score = snap.score,
                            kills = snap.kills,
                            alive = true,
                            boosting = snap.isBoosting,
                            activeSkill = snap.activeSkillId,
                        )
                    } else if (!sentFinalDeath) {
                        sentFinalDeath = true
                        bluetoothManager.sendLiveState(
                            posX = snap.playerPosX,
                            posZ = snap.playerPosZ,
                            angle = snap.playerAngle,
                            length = snap.length,
                            score = snap.score,
                            kills = snap.kills,
                            alive = false,
                            boosting = false,
                            activeSkill = "",
                        )
                    }
                    if (!isHost && snap.lastPickupClaimToken.isNotBlank() && snap.lastPickupClaimToken != lastSentBtClaim) {
                        val parts = snap.lastPickupClaimToken.split(':')
                        val pid = parts.getOrNull(0)?.toIntOrNull()
                        val epoch = parts.getOrNull(1)?.toIntOrNull()
                        if (pid != null && epoch != null) {
                            bluetoothManager.sendGuestPickupClaim(pid, epoch)
                            lastSentBtClaim = snap.lastPickupClaimToken
                        }
                    }
                    bluetoothManager.drainRespawnEvents().forEach { ev ->
                        simulation.applyRemotePlayerRespawn(
                            uid = ev.uid,
                            x = ev.x,
                            z = ev.z,
                            angle = ev.angle,
                            score = ev.score,
                            length = ev.length,
                            kills = ev.kills,
                            mass = ev.mass,
                        )
                    }
                    bluetoothManager.drainLootDropEvents().forEach { loot ->
                        simulation.spawnRemoteLootDrop(loot.x, loot.z, loot.coinCount, loot.eventId, loot.spinePoints, loot.lootSizeScale)
                    }
                    simulation.drainBossTransferEvents().forEach { ev ->
                        bluetoothManager.sendBossTransfer(ev.newBossUid, ev.defeatedBossName, ev.killerName)
                    }
                    bluetoothManager.drainBossTransferEvents().forEach { ev ->
                        simulation.applyRemoteBossTransfer(ev.newBossUid, ev.defeatedBossName, ev.killerName)
                    }
                    if (isHost) {
                        simulation.drainLootDropEvents().forEach { loot ->
                            bluetoothManager.sendLootDrop(loot.x, loot.z, loot.coinCount, loot.eventId, loot.spinePoints, loot.lootSizeScale)
                        }
                        bluetoothManager.drainGuestPickupClaims().forEach { (id, epoch) ->
                            simulation.applyHostPickupClaim(id, epoch)
                        }
                        if (tick % 2 == 0) {
                            bluetoothManager.sendHostBotStates(simulation.exportLocalAiBotsSnapshot())
                            bluetoothManager.sendHostPickups(simulation.exportSkillPickupsSnapshot())
                        }
                    }
                    tick += 1
                    delay(38L) // ~26 Hz low-latency Bluetooth state packets, ~13 Hz bot & pickup sync
                }
                // Send final snapshot to Bluetooth peers
                if (!sentFinalDeath) {
                    val finalSnap = simulation.buildHudSnapshot()
                    bluetoothManager.sendLiveState(
                        posX = finalSnap.playerPosX,
                        posZ = finalSnap.playerPosZ,
                        angle = finalSnap.playerAngle,
                        length = finalSnap.length,
                        score = finalSnap.score,
                        kills = finalSnap.kills,
                        alive = finalSnap.playerAlive,
                        boosting = false,
                        activeSkill = "",
                    )
                }
                if (isHost) {
                    bluetoothManager.sendHostBotStates(simulation.exportLocalAiBotsSnapshot())
                    bluetoothManager.sendHostPickups(simulation.exportSkillPickupsSnapshot())
                }
            }
        }
    }

    private fun onMatchCompleted(result: MatchResultSummary, onlineRoomCode: String?, isBluetooth: Boolean) {
        viewModelScope.launch {
            val prevProfile = (profileState.value as? UiState.Success)?.data
            localPlayerRepository.recordMatchResult(
                modeId = _selectedMode.value.id,
                arenaId = _selectedArena.value.id,
                score = result.finalScore,
                maxLength = result.maxLength,
                coinsEarned = result.coinsEarned,
                rank = result.finalRank,
                victory = result.victory,
            )
            // Optional best-effort cloud sync when signed in online
            if (_onlineUserId.value != null && prevProfile != null) {
                onlinePlayerRepo?.recordMatchResult(
                    currentProfile = prevProfile,
                    score = result.finalScore,
                    maxLength = result.maxLength,
                    coinsEarned = result.coinsEarned,
                    victory = result.victory,
                )
            }
            if (onlineRoomCode != null && !simulation.isEndlessActive) {
                val snap = _hudSnapshot.value
                val top = snap.leaderboard.firstOrNull()
                val room = activeRoomState.value
                val myUid = _onlineUserId.value
                if (room != null && myUid != null && room.status == "playing" &&
                    (room.hostId == myUid || room.hostId !in room.memberUids)
                ) {
                    withTimeoutOrNull(1800L) {
                        onlineMultiplayerRepo?.finishMatch(onlineRoomCode, top?.uid, top?.name)
                    }
                }
            }
            if (isBluetooth && !simulation.isEndlessActive && btLobbyState.value.isHost && btLobbyState.value.status == "playing") {
                val snap = _hudSnapshot.value
                val top = snap.leaderboard.firstOrNull()
                bluetoothManager.hostFinishMatch(top?.uid, top?.name)
            }
        }
    }

    private fun stopGameLoops() {
        hudPollingJob?.cancel()
        hudPollingJob = null
        mpSyncJob?.cancel()
        mpSyncJob = null
        btSyncJob?.cancel()
        btSyncJob = null
    }

    fun togglePause() {
        if (simulation.matchEnded) {
            _isPaused.value = false
            simulation.isPaused = false
            return
        }
        soundEngine.playButtonTap()
        val next = !_isPaused.value
        _isPaused.value = next
        simulation.isPaused = next
        if (next) {
            simulation.boostInputHeld = false
            soundEngine.setBoostActive(false)
            soundEngine.setBossWarningIntensity(0f)
        }
    }

    fun restartMatch() {
        soundEngine.setBoostActive(false)
        simulation.boostInputHeld = false
        simulation.steerAngleInput = null
        if (_selectedMode.value == GameMode.BLUETOOTH_MULTIPLAYER) {
            soundEngine.setMatchIntensity(false)
            stopGameLoops()
            _isPaused.value = false
            simulation.isPaused = false
            launchedBluetoothMatch = false
            bluetoothManager.resetToWaitingIfHost()
            _currentScreen.value = AppScreen.MULTIPLAYER
            renderer.sceneMode = RenderSceneMode.ARENA
        } else if (_selectedMode.value.isMultiplayer) {
            navigateToMenu()
        } else {
            launchSinglePlayerMatch()
        }
    }

    fun setSteerAngle(angleRad: Float?) {
        if (simulation.isSpectating || simulation.matchEnded) {
            simulation.steerAngleInput = null
            return
        }
        simulation.steerAngleInput = angleRad
    }

    fun setBoostHeld(held: Boolean) {
        if (simulation.isSpectating || simulation.matchEnded) {
            simulation.boostInputHeld = false
            soundEngine.setBoostActive(false)
            return
        }
        if (held && !simulation.boostInputHeld) {
            soundEngine.playBoostPulse()
        }
        if (!held) {
            soundEngine.setBoostActive(false)
        }
        simulation.boostInputHeld = held
    }

    fun cycleSpectatorTarget(delta: Int) {
        soundEngine.playButtonTap()
        simulation.cycleSpectatorTarget(delta)
    }

    fun leaveSpectatorMatch() {
        soundEngine.playButtonTap()
        simulation.leaveSpectatorMatch()
    }

    fun respawnInBluetoothMatch() {
        val allowed = _selectedMode.value == GameMode.BLUETOOTH_MULTIPLAYER ||
            (_selectedMode.value.isMultiplayer && simulation.isEndlessActive)
        if (!allowed || simulation.matchEnded) return
        val spawn = simulation.respawnLocalPlayerPreservingProgress() ?: return
        val player = simulation.snakes.firstOrNull { it.isPlayer } ?: return
        soundEngine.playMatchStart()
        renderer.requestCameraSnap()
        _hudSnapshot.value = simulation.buildHudSnapshot()
        if (_selectedMode.value == GameMode.BLUETOOTH_MULTIPLAYER) {
            bluetoothManager.sendPlayerRespawn(
                uid = player.uid,
                x = spawn.first,
                z = spawn.second,
                angle = spawn.third,
                score = player.score,
                length = player.displayLength,
                kills = player.kills,
                mass = player.mass,
            )
        } else {
            val code = _activeRoomCode.value ?: return
            viewModelScope.launch {
                withTimeoutOrNull(1400L) {
                    onlineMultiplayerRepo?.resetPlayerForMatchStart(
                        roomCode = code,
                        posX = spawn.first.toDouble(),
                        posZ = spawn.second.toDouble(),
                        angle = spawn.third.toDouble(),
                    )
                }
            }
        }
    }

    fun activateSkill(skill: SkillType) {
        if (_isPaused.value || simulation.matchEnded || simulation.isSpectating) return
        simulation.triggerPlayerSkill(skill)
    }

    fun previewCosmetics(
        skinId: String? = null,
        eyeId: String? = null,
        accessoryId: String? = null,
        trailId: String? = null,
    ) {
        val profile = (profileState.value as? UiState.Success)?.data
        renderer.previewSkinId = skinId ?: profile?.equippedSkin ?: renderer.previewSkinId
        renderer.previewEyeId = eyeId ?: profile?.equippedEye ?: renderer.previewEyeId
        renderer.previewAccessoryId = accessoryId ?: profile?.equippedAccessory ?: renderer.previewAccessoryId
        renderer.previewTrailId = trailId ?: profile?.equippedTrail ?: renderer.previewTrailId
    }

    fun previewSkill(skill: SkillType) {
        soundEngine.playButtonTap()
        resetPreviewToEquipped()
        renderer.sceneMode = RenderSceneMode.SKILL_PREVIEW
        renderer.previewSkillId = skill.id
    }

    fun resetPreviewToEquipped() {
        val profile = (profileState.value as? UiState.Success)?.data ?: return
        renderer.previewSkinId = profile.equippedSkin
        renderer.previewEyeId = profile.equippedEye
        renderer.previewAccessoryId = profile.equippedAccessory
        renderer.previewTrailId = profile.equippedTrail
    }

    fun upgradeOrUnlockSkill(skill: SkillType) {
        if (shopActionInFlight || !skill.isGrantable) return
        soundEngine.playButtonTap()
        val profile = (profileState.value as? UiState.Success)?.data ?: return
        val currentLevels = liveSkillLevelsOverride.value ?: settings.value.skillLevels
        val currentLevel = (currentLevels[skill] ?: 0).coerceIn(0, SkillCatalog.MAX_LEVEL)
        val cost = SkillCatalog.upgradeCostCoins(skill, currentLevel)
        if (cost == null) {
            _statusMessage.value = "${skill.displayName} is already MAX level"
            return
        }
        if (profile.totalCoins < cost) {
            _statusMessage.value = "Need $cost coins to ${if (currentLevel == 0) "unlock" else "upgrade"} ${skill.displayName}"
            return
        }
        shopActionInFlight = true
        viewModelScope.launch {
            try {
                localPlayerRepository.spendCoins(cost.toLong())
                    .onSuccess {
                        val nextLevel = currentLevel + 1
                        val updated = currentLevels.toMutableMap().apply { put(skill, nextLevel) }
                        liveSkillLevelsOverride.value = updated
                        simulation.playerSkillLevels = updated
                        settingsRepository.updateSkillLevels(updated)
                        if (_onlineUserId.value != null) {
                            onlinePlayerRepo?.spendCoins(profile, cost.toLong())
                        }
                        renderer.sceneMode = RenderSceneMode.SKILL_PREVIEW
                        renderer.previewSkillId = skill.id
                        soundEngine.playDailyReward()
                        val upgradedStats = SkillCatalog.statsFor(skill, nextLevel)
                        _statusMessage.value = if (currentLevel == 0) {
                            "${skill.displayName} unlocked at Lv.1 (${upgradedStats.powerValueText})!"
                        } else {
                            "${skill.displayName} upgraded to Lv.$nextLevel (${upgradedStats.powerValueText})!"
                        }
                    }
                    .onFailure {
                        _statusMessage.value = it.localizedMessage ?: "Unable to unlock skill"
                    }
            } finally {
                shopActionInFlight = false
            }
        }
    }

    // Offline-first Shop actions + optional cloud mirror
    fun equipOrBuySkin(skinId: String) {
        if (shopActionInFlight) return
        soundEngine.playButtonTap()
        val profile = (profileState.value as? UiState.Success)?.data ?: return
        shopActionInFlight = true
        viewModelScope.launch {
            try {
                localPlayerRepository.unlockAndEquipSkin(skinId)
                    .onSuccess {
                        if (_onlineUserId.value != null) {
                            onlinePlayerRepo?.unlockAndEquipSkin(profile, skinId)
                        }
                    }
                    .onFailure { _statusMessage.value = it.localizedMessage }
            } finally {
                shopActionInFlight = false
            }
        }
    }

    fun equipOrBuyEye(eyeId: String) {
        if (shopActionInFlight) return
        soundEngine.playButtonTap()
        val profile = (profileState.value as? UiState.Success)?.data ?: return
        shopActionInFlight = true
        viewModelScope.launch {
            try {
                localPlayerRepository.unlockAndEquipEye(eyeId)
                    .onSuccess {
                        if (_onlineUserId.value != null) {
                            onlinePlayerRepo?.unlockAndEquipEye(profile, eyeId)
                        }
                    }
                    .onFailure { _statusMessage.value = it.localizedMessage }
            } finally {
                shopActionInFlight = false
            }
        }
    }

    fun equipOrBuyAccessory(accessoryId: String) {
        if (shopActionInFlight) return
        soundEngine.playButtonTap()
        val profile = (profileState.value as? UiState.Success)?.data ?: return
        shopActionInFlight = true
        viewModelScope.launch {
            try {
                localPlayerRepository.unlockAndEquipAccessory(accessoryId)
                    .onSuccess {
                        if (_onlineUserId.value != null) {
                            onlinePlayerRepo?.unlockAndEquipAccessory(profile, accessoryId)
                        }
                    }
                    .onFailure { _statusMessage.value = it.localizedMessage }
            } finally {
                shopActionInFlight = false
            }
        }
    }

    fun equipOrBuyTrail(trailId: String) {
        if (shopActionInFlight) return
        soundEngine.playButtonTap()
        val profile = (profileState.value as? UiState.Success)?.data ?: return
        shopActionInFlight = true
        viewModelScope.launch {
            try {
                localPlayerRepository.unlockAndEquipTrail(trailId)
                    .onSuccess {
                        if (_onlineUserId.value != null) {
                            onlinePlayerRepo?.unlockAndEquipTrail(profile, trailId)
                        }
                    }
                    .onFailure { _statusMessage.value = it.localizedMessage }
            } finally {
                shopActionInFlight = false
            }
        }
    }

    fun updatePlayerName(name: String) {
        viewModelScope.launch {
            localPlayerRepository.updateDisplayName(name)
                .onSuccess {
                    _statusMessage.value = "Display name updated"
                    if (_onlineUserId.value != null) {
                        onlinePlayerRepo?.updateDisplayName(name)
                    }
                }
                .onFailure { _statusMessage.value = it.localizedMessage }
        }
    }

    fun updateAvatar(avatarId: String) {
        soundEngine.playButtonTap()
        viewModelScope.launch {
            localPlayerRepository.updateAvatar(avatarId)
                .onSuccess {
                    _statusMessage.value = "Profile avatar updated"
                }
                .onFailure { _statusMessage.value = it.localizedMessage }
        }
    }

    // Bluetooth Multiplayer Actions
    fun refreshBluetoothStatus() {
        _btEnabledState.value = bluetoothManager.isBluetoothEnabled()
        _btHasPermissionsState.value = bluetoothManager.hasRequiredPermissions()
    }

    fun isBluetoothSupported(): Boolean = bluetoothManager.isBluetoothSupported()
    fun isBluetoothEnabled(): Boolean = bluetoothManager.isBluetoothEnabled()
    fun hasBluetoothPermissions(): Boolean = bluetoothManager.hasRequiredPermissions()
    fun btRequiredPermissions(): Array<String> = bluetoothManager.requiredPermissions()

    fun refreshBluetoothDevices() {
        refreshBluetoothStatus()
        bluetoothManager.refreshPairedDevices()
    }

    fun startBluetoothScan() {
        soundEngine.playButtonTap()
        refreshBluetoothStatus()
        bluetoothManager.startDiscovery()
    }

    fun hostBluetoothArena() {
        soundEngine.playButtonTap()
        refreshBluetoothStatus()
        val profile = (profileState.value as? UiState.Success)?.data ?: return
        bluetoothManager.hostArena(profile, _selectedArena.value)
    }

    fun joinBluetoothDevice(address: String) {
        soundEngine.playButtonTap()
        refreshBluetoothStatus()
        val profile = (profileState.value as? UiState.Success)?.data ?: return
        bluetoothManager.joinDevice(address, profile)
    }

    fun updateBluetoothArenaSettings(
        arena: ArenaTheme,
        fillWithBots: Boolean,
        endlessMode: Boolean = btLobbyState.value.endlessMode,
    ) {
        soundEngine.playButtonTap()
        bluetoothManager.updateArenaSettings(arena, fillWithBots, endlessMode)
    }

    fun toggleBluetoothReady(ready: Boolean) {
        soundEngine.playButtonTap()
        bluetoothManager.toggleGuestReady(ready)
    }

    fun startBluetoothMatch() {
        soundEngine.playButtonTap()
        bluetoothManager.hostStartCountdownAndMatch()
    }

    fun leaveBluetoothSession() {
        soundEngine.playButtonTap()
        launchedBluetoothMatch = false
        bluetoothManager.leaveSession()
    }

    // Online Multiplayer Actions
    fun quickMatchmaking() {
        soundEngine.playButtonTap()
        val repo = onlineMultiplayerRepo ?: run {
            _statusMessage.value = "Sign in with Google to join online rooms"
            return
        }
        val profile = (profileState.value as? UiState.Success)?.data ?: return
        _multiplayerBusy.value = true
        viewModelScope.launch {
            repo.findOrCreatePublicMatch(profile, _selectedArena.value)
                .onSuccess { room -> _activeRoomCode.value = room.roomCode }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Matchmaking failed" }
            _multiplayerBusy.value = false
        }
    }

    fun createPrivateRoom(endlessMode: Boolean = false) {
        soundEngine.playButtonTap()
        val repo = onlineMultiplayerRepo ?: run {
            _statusMessage.value = "Sign in with Google to create online rooms"
            return
        }
        val profile = (profileState.value as? UiState.Success)?.data ?: return
        _multiplayerBusy.value = true
        viewModelScope.launch {
            repo.createRoom(profile, _selectedArena.value, isPrivate = true, maxPlayers = 8, endlessMode = endlessMode)
                .onSuccess { room -> _activeRoomCode.value = room.roomCode }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Could not create room" }
            _multiplayerBusy.value = false
        }
    }

    fun joinRoomByCode(code: String) {
        soundEngine.playButtonTap()
        val repo = onlineMultiplayerRepo ?: run {
            _statusMessage.value = "Sign in with Google to join online rooms"
            return
        }
        val profile = (profileState.value as? UiState.Success)?.data ?: return
        _multiplayerBusy.value = true
        viewModelScope.launch {
            repo.joinRoomByCode(code, profile)
                .onSuccess { room -> _activeRoomCode.value = room.roomCode }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Could not join room" }
            _multiplayerBusy.value = false
        }
    }

    fun toggleReadyInRoom(ready: Boolean) {
        val code = _activeRoomCode.value ?: return
        soundEngine.playButtonTap()
        viewModelScope.launch {
            onlineMultiplayerRepo?.toggleReady(code, ready)
        }
    }

    fun changeRoomArena(arena: ArenaTheme) {
        val code = _activeRoomCode.value ?: return
        soundEngine.playButtonTap()
        viewModelScope.launch {
            onlineMultiplayerRepo?.updateRoomArena(code, arena)
        }
    }

    fun changeRoomEndless(endlessMode: Boolean) {
        val code = _activeRoomCode.value ?: return
        soundEngine.playButtonTap()
        viewModelScope.launch {
            onlineMultiplayerRepo?.updateRoomEndless(code, endlessMode)
        }
    }

    fun hostStartMultiplayerMatch() {
        val code = _activeRoomCode.value ?: return
        soundEngine.playButtonTap()
        viewModelScope.launch {
            onlineMultiplayerRepo?.startCountdown(code)
                ?.onFailure { _statusMessage.value = it.localizedMessage }
        }
    }

    private fun runMultiplayerCountdown(room: MultiplayerRoom) {
        onlineCountdownJob?.cancel()
        onlineCountdownJob = viewModelScope.launch {
            for (c in 3 downTo 1) {
                if (activeRoomState.value?.roomCode != room.roomCode) return@launch
                _countdownSeconds.value = c
                soundEngine.playButtonTap()
                delay(900L)
            }
            _countdownSeconds.value = null
            if (room.hostId == _onlineUserId.value && activeRoomState.value?.status == "countdown") {
                withTimeoutOrNull(1800L) {
                    onlineMultiplayerRepo?.startMatch(room.roomCode)
                }
            }
        }
    }

    fun leaveActiveRoom() {
        val code = _activeRoomCode.value ?: return
        soundEngine.playButtonTap()
        onlineCountdownJob?.cancel()
        onlineCountdownJob = null
        _activeRoomCode.value = null
        _countdownSeconds.value = null
        launchedMultiplayerMatchCode = null
        viewModelScope.launch {
            withTimeoutOrNull(1800L) {
                onlineMultiplayerRepo?.leaveRoom(code)
            }
        }
    }

    // Settings mutations
    fun setMusicVolume(v: Float) {
        val clamped = if (v.isNaN()) 0f else v.coerceIn(0f, 1f)
        liveMusicVolumeOverride.value = clamped
        soundEngine.musicVolume = clamped
        musicPersistJob?.cancel()
        musicPersistJob = viewModelScope.launch {
            delay(180L)
            settingsRepository.updateMusicVolume(clamped)
            if (liveMusicVolumeOverride.value == clamped) {
                liveMusicVolumeOverride.value = null
            }
        }
    }

    fun setSfxVolume(v: Float) {
        val clamped = if (v.isNaN()) 0f else v.coerceIn(0f, 1f)
        liveSfxVolumeOverride.value = clamped
        soundEngine.sfxVolume = clamped
        sfxPersistJob?.cancel()
        sfxPersistJob = viewModelScope.launch {
            delay(180L)
            settingsRepository.updateSfxVolume(clamped)
            if (liveSfxVolumeOverride.value == clamped) {
                liveSfxVolumeOverride.value = null
            }
        }
    }

    fun setGraphicsQuality(q: GraphicsQuality) {
        soundEngine.playButtonTap()
        renderer.quality = q
        viewModelScope.launch { settingsRepository.updateGraphicsQuality(q) }
    }
    fun setAiDifficulty(d: AiDifficulty) {
        soundEngine.playButtonTap()
        viewModelScope.launch { settingsRepository.updateAiDifficulty(d) }
    }
    fun setFloatingJoystick(f: Boolean) {
        soundEngine.playButtonTap()
        viewModelScope.launch { settingsRepository.updateFloatingJoystick(f) }
    }
    fun setHapticsEnabled(h: Boolean) {
        soundEngine.playButtonTap()
        viewModelScope.launch { settingsRepository.updateHapticsEnabled(h) }
    }

    // Give the player 100 coins if 24 hours have passed since the last claim
    fun claimDailyReward() {
        if (dailyRewardInFlight) return
        dailyRewardInFlight = true
        viewModelScope.launch {
            try {
                val nowMs = System.currentTimeMillis()
                val lastClaimMs = settingsRepository.getLastDailyRewardAtMs()
                val elapsedMs = (nowMs - lastClaimMs).coerceAtLeast(0L)
                if (lastClaimMs > 0L && elapsedMs < DAILY_REWARD_COOLDOWN_MS) {
                    soundEngine.playButtonTap()
                    val remainingMs = DAILY_REWARD_COOLDOWN_MS - elapsedMs
                    val hours = remainingMs / 3_600_000L
                    val minutes = ((remainingMs % 3_600_000L) / 60_000L)
                        .coerceAtLeast(if (hours == 0L) 1L else 0L)
                    _statusMessage.value = "Daily Reward claimed! Next 100 coins in ${hours}h ${minutes}m"
                    return@launch
                }

                // Save timestamp first so fast double-taps cannot claim twice
                settingsRepository.updateLastDailyRewardAtMs(nowMs)
                val prevProfile = (profileState.value as? UiState.Success)?.data
                localPlayerRepository.addCoins(DAILY_REWARD_COINS)
                if (_onlineUserId.value != null && prevProfile != null) {
                    onlinePlayerRepo?.addCoins(prevProfile, DAILY_REWARD_COINS)
                }
                soundEngine.playDailyReward()
                _statusMessage.value = "Daily Reward claimed! +$DAILY_REWARD_COINS coins added"
            } finally {
                dailyRewardInFlight = false
            }
        }
    }

    fun showStatusMessage(msg: String) {
        _statusMessage.value = msg
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun clearPendingInviteRoomCode() {
        _pendingInviteRoomCode.value = null
    }

    fun handleDeepLink(uri: Uri?) {
        if (uri == null) return
        val room = if (uri.isHierarchical) {
            uri.getQueryParameter("room")
                ?.trim()
                ?.uppercase()
                ?.filter { it.isLetterOrDigit() }
                ?.take(12)
        } else {
            null
        }
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path?.lowercase().orEmpty()

        when {
            !room.isNullOrBlank() -> {
                _pendingInviteRoomCode.value = room
                openScreen(AppScreen.MULTIPLAYER)
                if (onlineMultiplayerRepo != null) {
                    joinRoomByCode(room)
                } else {
                    _statusMessage.value = "Room invite $room ready — sign in on Online Cloud tab to join"
                }
            }
            host == "join" || host == "multiplayer" || path.contains("join") || path.contains("multiplayer") -> {
                openScreen(AppScreen.MULTIPLAYER)
            }
            host == "play" || path.contains("play") -> {
                if (_currentScreen.value != AppScreen.PLAYING) {
                    startSinglePlayerGame()
                }
            }
            else -> {
                if (_currentScreen.value != AppScreen.PLAYING) {
                    navigateToMenu()
                }
                _statusMessage.value = "Opened Venom via link"
            }
        }
    }

    fun onAppPaused() {
        soundEngine.setPaused(true)
        simulation.boostInputHeld = false
        simulation.steerAngleInput = null
        if (_currentScreen.value == AppScreen.PLAYING &&
            !_selectedMode.value.isMultiplayer &&
            !simulation.matchEnded &&
            !_isPaused.value
        ) {
            _isPaused.value = true
            simulation.isPaused = true
        }
    }

    fun onAppResumed() {
        soundEngine.setPaused(false)
        refreshBluetoothStatus()
    }

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    override fun onCleared() {
        super.onCleared()
        stopGameLoops()
        bluetoothManager.release()
        soundEngine.release()
    }

    companion object {
        private const val TAG = "GameViewModel"
        const val DAILY_REWARD_COINS = 100L
        const val DAILY_REWARD_COOLDOWN_MS = 24L * 60L * 60L * 1000L
    }
}
