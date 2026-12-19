package com.example

import com.example.data.BluetoothController
import com.example.data.BluetoothLobbyState
import com.example.data.BtDeviceItem
import com.example.data.LocalMatchRecordEntity
import com.example.data.LocalPlayerDao
import com.example.data.LocalPlayerRepository
import com.example.data.LocalProfileEntity
import com.example.data.SettingsStore
import com.example.model.AiDifficulty
import com.example.model.AppSettings
import com.example.model.ArenaTheme
import com.example.model.GameMode
import com.example.model.GraphicsQuality
import com.example.model.RoomPlayer
import com.example.model.SkillType
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.render.RenderSceneMode
import com.example.viewmodel.AppScreen
import com.example.viewmodel.GameViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ButtonAndGameFlowTest {

    private class FakeLocalPlayerDao : LocalPlayerDao {
        private val profileFlow = MutableStateFlow<LocalProfileEntity?>(null)
        private val matchesFlow = MutableStateFlow<List<LocalMatchRecordEntity>>(emptyList())

        override fun observeProfile(profileId: String): Flow<LocalProfileEntity?> = profileFlow

        override suspend fun getProfileOnce(profileId: String): LocalProfileEntity? = profileFlow.value

        override suspend fun upsertProfile(profile: LocalProfileEntity) {
            profileFlow.value = profile
        }

        override suspend fun insertMatchRecord(record: LocalMatchRecordEntity) {
            matchesFlow.value = (listOf(record) + matchesFlow.value).sortedByDescending { it.score }
        }

        override fun observeTopMatches(): Flow<List<LocalMatchRecordEntity>> = matchesFlow
    }

    private class FakeSettingsStore : SettingsStore {
        private val state = MutableStateFlow(AppSettings())
        override val settingsFlow: Flow<AppSettings> = state.asStateFlow()

        override suspend fun updateMusicVolume(volume: Float) {
            state.value = state.value.copy(musicVolume = volume.coerceIn(0f, 1f))
        }

        override suspend fun updateSfxVolume(volume: Float) {
            state.value = state.value.copy(sfxVolume = volume.coerceIn(0f, 1f))
        }

        override suspend fun updateGraphicsQuality(quality: GraphicsQuality) {
            state.value = state.value.copy(graphicsQuality = quality)
        }

        override suspend fun updateAiDifficulty(difficulty: AiDifficulty) {
            state.value = state.value.copy(aiDifficulty = difficulty)
        }

        override suspend fun updateFloatingJoystick(floating: Boolean) {
            state.value = state.value.copy(floatingJoystick = floating)
        }

        override suspend fun updateHapticsEnabled(enabled: Boolean) {
            state.value = state.value.copy(hapticsEnabled = enabled)
        }

        override suspend fun getLastDailyRewardAtMs(): Long = state.value.lastDailyRewardAtMs

        override suspend fun updateLastDailyRewardAtMs(timestampMs: Long) {
            state.value = state.value.copy(lastDailyRewardAtMs = timestampMs)
        }

        override suspend fun updateSkillLevels(levels: Map<SkillType, Int>) {
            state.value = state.value.copy(skillLevels = levels)
        }
    }

    private class FakeBluetoothController : BluetoothController {
        var supported = true
        var enabled = true
        var permissionsGranted = true
        var scanCalls = 0
        var refreshCalls = 0
        var hostedCalls = 0
        var joinedAddress: String? = null
        var readyValue: Boolean? = null
        var startMatchCalls = 0
        var resetWaitingCalls = 0
        var leaveCalls = 0

        private val _paired = MutableStateFlow<List<BtDeviceItem>>(emptyList())
        override val pairedDevices: StateFlow<List<BtDeviceItem>> = _paired.asStateFlow()

        private val _discovered = MutableStateFlow<List<BtDeviceItem>>(emptyList())
        override val discoveredDevices: StateFlow<List<BtDeviceItem>> = _discovered.asStateFlow()

        private val _scanning = MutableStateFlow(false)
        override val isScanning: StateFlow<Boolean> = _scanning.asStateFlow()

        private val _connecting = MutableStateFlow(false)
        override val isConnecting: StateFlow<Boolean> = _connecting.asStateFlow()

        private val _lobby = MutableStateFlow(BluetoothLobbyState())
        override val lobbyState: StateFlow<BluetoothLobbyState> = _lobby.asStateFlow()

        private val _errors = MutableStateFlow<String?>(null)
        override val errorEvents: StateFlow<String?> = _errors.asStateFlow()

        override fun isBluetoothSupported(): Boolean = supported
        override fun isBluetoothEnabled(): Boolean = enabled
        override fun requiredPermissions(): Array<String> = arrayOf("BT_PERM")
        override fun hasRequiredPermissions(): Boolean = permissionsGranted
        override fun refreshPairedDevices() { refreshCalls++ }
        override fun startDiscovery() { scanCalls++ }
        override fun stopDiscovery() { _scanning.value = false }
        override fun hostArena(profile: UserProfile, preferredArena: ArenaTheme) {
            hostedCalls++
            _lobby.value = BluetoothLobbyState(
                active = true,
                isHost = true,
                hostId = profile.userId,
                arenaId = preferredArena.id,
            )
        }
        override fun joinDevice(address: String, profile: UserProfile) { joinedAddress = address }
        override fun updateArenaSettings(arena: ArenaTheme, fillWithBots: Boolean, endlessMode: Boolean) {
            _lobby.value = _lobby.value.copy(arenaId = arena.id, fillWithBots = fillWithBots, endlessMode = endlessMode)
        }
        override fun toggleGuestReady(ready: Boolean) { readyValue = ready }
        override fun hostStartCountdownAndMatch() { startMatchCalls++ }
        override fun sendLiveState(posX: Float, posZ: Float, angle: Float, length: Int, score: Int, kills: Int, alive: Boolean, boosting: Boolean, activeSkill: String) {}
        override fun sendHostBotStates(bots: List<RoomPlayer>) {}
        override fun sendHostPickups(pickups: List<com.example.engine.SkillPickupSyncState>) {}
        override fun sendGuestPickupClaim(pickupId: Int, epoch: Int) {}
        override fun drainGuestPickupClaims(): List<Pair<Int, Int>> = emptyList()
        override fun sendPlayerRespawn(
            uid: String,
            x: Float,
            z: Float,
            angle: Float,
            score: Int,
            length: Int,
            kills: Int,
            mass: Float,
        ) {}
        override fun drainRespawnEvents(): List<com.example.data.BtRespawnEvent> = emptyList()
        override fun hostFinishMatch(winnerUid: String?, winnerName: String?) {}
        override fun resetToWaitingIfHost() { resetWaitingCalls++ }
        override fun localSessionUid(): String = "bt_local"
        override fun clearError() { _errors.value = null }
        override fun leaveSession() {
            leaveCalls++
            _lobby.value = BluetoothLobbyState()
        }
        override fun release() {}
    }

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var dao: FakeLocalPlayerDao
    private lateinit var settingsStore: FakeSettingsStore
    private lateinit var btController: FakeBluetoothController
    private lateinit var vm: GameViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        dao = FakeLocalPlayerDao()
        settingsStore = FakeSettingsStore()
        btController = FakeBluetoothController()
        vm = GameViewModel(
            localPlayerRepository = LocalPlayerRepository(dao),
            bluetoothManager = btController,
            settingsRepository = settingsStore,
        )
    }

    @After
    fun tearDown() {
        vm.navigateToMenu()
        vm.soundEngine.release()
        Dispatchers.resetMain()
    }

    @Test
    fun `navigation buttons switch every screen and back to main menu`() {
        assertEquals(AppScreen.MAIN_MENU, vm.currentScreen.value)

        vm.openShop(2)
        assertEquals(AppScreen.SHOP, vm.currentScreen.value)
        assertEquals(2, vm.shopInitialTab.value)
        assertEquals(RenderSceneMode.SHOP_PREVIEW, vm.renderer.sceneMode)

        vm.navigateToMenu()
        assertEquals(AppScreen.MAIN_MENU, vm.currentScreen.value)
        assertEquals(RenderSceneMode.ARENA, vm.renderer.sceneMode)

        vm.openScreen(AppScreen.SKILLS)
        assertEquals(AppScreen.SKILLS, vm.currentScreen.value)
        assertEquals(RenderSceneMode.SKILL_PREVIEW, vm.renderer.sceneMode)

        vm.openScreen(AppScreen.MULTIPLAYER)
        assertEquals(AppScreen.MULTIPLAYER, vm.currentScreen.value)
        assertTrue(btController.refreshCalls >= 1)

        vm.openScreen(AppScreen.PROFILE_LEADERBOARD)
        assertEquals(AppScreen.PROFILE_LEADERBOARD, vm.currentScreen.value)

        vm.openScreen(AppScreen.SETTINGS)
        assertEquals(AppScreen.SETTINGS, vm.currentScreen.value)

        vm.navigateToMenu()
        assertEquals(AppScreen.MAIN_MENU, vm.currentScreen.value)
    }

    @Test
    fun `skills screen unlocks and upgrades human skills and activates in match`() {
        // Starter profile has 150 coins; MAGNET Lv.1 costs 100 coins
        vm.upgradeOrUnlockSkill(SkillType.MAGNET)
        val afterUnlock = (vm.profileState.value as UiState.Success).data!!
        assertEquals(50L, afterUnlock.totalCoins)
        assertEquals(1, vm.settings.value.skillLevels[SkillType.MAGNET])

        // Insufficient coins for SPEED Lv.1 (100 coins) leaves balance & level untouched
        vm.upgradeOrUnlockSkill(SkillType.SPEED)
        assertEquals(50L, (vm.profileState.value as UiState.Success).data!!.totalCoins)
        assertEquals(null, vm.settings.value.skillLevels[SkillType.SPEED])

        // Start match, collect a ground MAGNET pickup, and activate it
        vm.startSinglePlayerGame()
        val pickup = vm.simulation.skillPickups.first()
        pickup.skill = SkillType.MAGNET
        val player = vm.simulation.snakes.first { it.isPlayer }
        player.resetAt(pickup.x, pickup.z, 0f, 8f)
        vm.simulation.step(0.02f)
        assertEquals(SkillType.MAGNET, vm.simulation.buildHudSnapshot().heldSkill)

        vm.activateSkill(SkillType.MAGNET)
        assertEquals(SkillType.MAGNET.id, vm.simulation.buildHudSnapshot().activeSkillId)
    }

    @Test
    fun `play button starts game, guards double tap, pause and restart work correctly`() {
        vm.selectMode(GameMode.ARENA_BATTLE)
        vm.selectArena(ArenaTheme.NEON)
        assertEquals(GameMode.ARENA_BATTLE, vm.selectedMode.value)
        assertEquals(ArenaTheme.NEON, vm.selectedArena.value)

        vm.startSinglePlayerGame()
        assertEquals(AppScreen.PLAYING, vm.currentScreen.value)
        assertFalse(vm.isPaused.value)

        // Simulate match progress then test double-tap startSinglePlayerGame() does not reset
        val firstPlayer = vm.simulation.snakes.first { it.isPlayer }
        firstPlayer.score = 777
        vm.startSinglePlayerGame()
        assertEquals(777, vm.simulation.snakes.first { it.isPlayer }.score)

        // Pause & resume buttons
        vm.togglePause()
        assertTrue(vm.isPaused.value)
        assertTrue(vm.simulation.isPaused)

        vm.togglePause()
        assertFalse(vm.isPaused.value)
        assertFalse(vm.simulation.isPaused)

        // Restart button resets match even when paused
        vm.togglePause()
        vm.restartMatch()
        assertFalse(vm.isPaused.value)
        assertEquals(AppScreen.PLAYING, vm.currentScreen.value)
        assertEquals(0, vm.simulation.snakes.first { it.isPlayer }.score)

        // Post-match guard: togglePause cannot open pause modal once matchEnded is true
        vm.simulation.matchEnded = true
        vm.togglePause()
        assertFalse(vm.isPaused.value)

        // Back/Home button exits to menu cleanly
        vm.navigateToMenu()
        assertEquals(AppScreen.MAIN_MENU, vm.currentScreen.value)
    }

    @Test
    fun `daily reward gives 100 coins once and enforces 24 hour cooldown`() {
        val beforeCoins = (vm.profileState.value as UiState.Success).data!!.totalCoins
        vm.claimDailyReward()
        val afterFirst = (vm.profileState.value as UiState.Success).data!!.totalCoins
        assertEquals(beforeCoins + GameViewModel.DAILY_REWARD_COINS, afterFirst)
        assertTrue(vm.statusMessage.value?.contains("+100") == true)

        // Immediate second tap should not add extra coins
        vm.clearStatusMessage()
        vm.claimDailyReward()
        val afterSecond = (vm.profileState.value as UiState.Success).data!!.totalCoins
        assertEquals(afterFirst, afterSecond)
        assertTrue(vm.statusMessage.value?.contains("Next 100 coins") == true)
    }

    @Test
    fun `shop buttons unlock, equip, and reject when coins are too low`() {
        // Starter profile has 150 coins; crimson_cobra costs 80 coins
        vm.equipOrBuySkin("crimson_cobra")
        var profile = (vm.profileState.value as UiState.Success).data!!
        assertEquals("crimson_cobra", profile.equippedSkin)
        assertTrue("crimson_cobra" in profile.unlockedSkins)
        assertEquals(70L, profile.totalCoins)

        // Legendary zamo costs 900 coins; should fail with Need message and preserve balance
        vm.clearStatusMessage()
        vm.equipOrBuySkin("zamo")
        profile = (vm.profileState.value as UiState.Success).data!!
        assertEquals("crimson_cobra", profile.equippedSkin)
        assertEquals(70L, profile.totalCoins)
        assertNotNull(vm.statusMessage.value)

        // Free/unlocked defaults equip without cost
        vm.equipOrBuyEye("classic_reptile")
        vm.equipOrBuyAccessory("none")
        vm.equipOrBuyTrail("standard_spark")
        assertEquals(70L, (vm.profileState.value as UiState.Success).data!!.totalCoins)
    }

    @Test
    fun `settings and profile buttons update preferences and display name`() {
        vm.setMusicVolume(0.4f)
        vm.setSfxVolume(0.3f)
        vm.setGraphicsQuality(GraphicsQuality.MEDIUM)
        vm.setAiDifficulty(AiDifficulty.EXPERT)
        vm.setFloatingJoystick(false)
        vm.setHapticsEnabled(false)

        val cfg = vm.settings.value
        assertEquals(0.4f, cfg.musicVolume, 0.001f)
        assertEquals(0.3f, cfg.sfxVolume, 0.001f)
        assertEquals(GraphicsQuality.MEDIUM, cfg.graphicsQuality)
        assertEquals(AiDifficulty.EXPERT, cfg.aiDifficulty)
        assertFalse(cfg.floatingJoystick)
        assertFalse(cfg.hapticsEnabled)

        // NaN guard on sliders
        vm.setMusicVolume(Float.NaN)
        vm.setSfxVolume(Float.NaN)
        assertEquals(0f, vm.settings.value.musicVolume, 0.001f)
        assertEquals(0f, vm.settings.value.sfxVolume, 0.001f)

        // Name update valid and invalid
        vm.updatePlayerName("A")
        assertTrue(vm.statusMessage.value?.contains("at least 2") == true)

        vm.updatePlayerName("VenomAce")
        assertEquals("VenomAce", (vm.profileState.value as UiState.Success).data!!.displayName)
    }

    @Test
    fun `multiplayer, bluetooth, and spectator controls trigger expected state and guards`() {
        // Offline online-tab buttons show sign-in prompt instead of failing silently
        vm.quickMatchmaking()
        assertTrue(vm.statusMessage.value?.contains("Sign in") == true)

        vm.clearStatusMessage()
        vm.createPrivateRoom()
        assertTrue(vm.statusMessage.value?.contains("Sign in") == true)

        vm.clearStatusMessage()
        vm.joinRoomByCode("ABC123")
        assertTrue(vm.statusMessage.value?.contains("Sign in") == true)

        // Reactive Bluetooth status flows update when OS state changes
        btController.enabled = false
        btController.permissionsGranted = false
        vm.onAppResumed()
        assertFalse(vm.btEnabledState.value)
        assertFalse(vm.btHasPermissionsState.value)

        btController.enabled = true
        btController.permissionsGranted = true
        vm.openScreen(AppScreen.MULTIPLAYER)
        assertTrue(vm.btEnabledState.value)
        assertTrue(vm.btHasPermissionsState.value)

        // Bluetooth actions
        vm.startBluetoothScan()
        assertEquals(1, btController.scanCalls)
        vm.hostBluetoothArena()
        assertEquals(1, btController.hostedCalls)
        vm.updateBluetoothArenaSettings(ArenaTheme.GOLDEN, false)
        assertEquals(ArenaTheme.GOLDEN.id, vm.btLobbyState.value.arenaId)
        assertFalse(vm.btLobbyState.value.fillWithBots)
        vm.startBluetoothMatch()
        assertEquals(1, btController.startMatchCalls)
        vm.leaveBluetoothSession()
        assertEquals(1, btController.leaveCalls)
        vm.joinBluetoothDevice("AA:BB:CC:DD:EE:FF")
        assertEquals("AA:BB:CC:DD:EE:FF", btController.joinedAddress)

        // Gameplay steering, boost, and spectator buttons
        vm.selectMode(GameMode.CLASSIC_SURVIVAL)
        vm.startSinglePlayerGame()
        vm.setSteerAngle(1.25f)
        assertEquals(1.25f, vm.simulation.steerAngleInput ?: 0f, 0.001f)
        vm.setBoostHeld(true)
        assertTrue(vm.simulation.boostInputHeld)
        vm.setBoostHeld(false)
        assertFalse(vm.simulation.boostInputHeld)

        vm.cycleSpectatorTarget(1)
        vm.leaveSpectatorMatch()
    }
}
