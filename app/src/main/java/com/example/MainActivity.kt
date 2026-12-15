package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.BluetoothMultiplayerManager
import com.example.data.LocalPlayerRepository
import com.example.data.SettingsRepository
import com.example.data.authStateFlow
import com.example.data.onGoogleSignInClicked
import com.example.data.signOutUser
import com.example.engine.Math3D
import com.example.model.UiState
import com.example.ui.GameplayScreen
import com.example.ui.MainMenuScreen
import com.example.ui.MultiplayerScreen
import com.example.ui.ProfileLeaderboardScreen
import com.example.ui.SettingsScreen
import com.example.ui.ShopScreen
import com.example.ui.theme.SnakeArenaTheme
import com.example.viewmodel.AppScreen
import com.example.viewmodel.GameViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlin.math.hypot

class MainActivity : ComponentActivity() {
    internal var activeViewModel: GameViewModel? = null
    private var lastTriggerBoost = false
    private var incomingDeepLinkUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        incomingDeepLinkUri = intent?.data
        setContent {
            SnakeArenaTheme {
                SnakeArenaRoot(
                    deepLinkUri = incomingDeepLinkUri,
                    onDeepLinkConsumed = { incomingDeepLinkUri = null },
                    onBindViewModel = { activeViewModel = it },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val data = intent.data
        if (data != null) {
            incomingDeepLinkUri = data
        }
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        val vm = activeViewModel
        if (vm != null &&
            vm.currentScreen.value == AppScreen.PLAYING &&
            (ev.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK &&
            ev.action == MotionEvent.ACTION_MOVE
        ) {
            val x = ev.getAxisValue(MotionEvent.AXIS_X)
            val y = ev.getAxisValue(MotionEvent.AXIS_Y)
            if (hypot(x, y) > 0.22f) {
                vm.setSteerAngle(Math3D.directionToAngle(x, y))
            }
            val triggerBoost = ev.getAxisValue(MotionEvent.AXIS_RTRIGGER) > 0.4f ||
                ev.getAxisValue(MotionEvent.AXIS_GAS) > 0.4f
            if (triggerBoost != lastTriggerBoost) {
                lastTriggerBoost = triggerBoost
                vm.setBoostHeld(triggerBoost)
            }
            return true
        }
        return super.dispatchGenericMotionEvent(ev)
    }
}

@Composable
fun SnakeArenaRoot(
    auth: FirebaseAuth? = runCatching { Firebase.auth }.getOrNull(),
    deepLinkUri: Uri? = null,
    onDeepLinkConsumed: () -> Unit = {},
    onBindViewModel: (GameViewModel?) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val vm: GameViewModel = viewModel(
        key = "snake_arena_offline_first_vm",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                GameViewModel(
                    localPlayerRepository = LocalPlayerRepository(app),
                    bluetoothManager = BluetoothMultiplayerManager(app),
                    settingsRepository = SettingsRepository(app),
                )
            }
        }
    )

    val authFlow = remember(auth) { auth?.authStateFlow() ?: flowOf(null) }
    val currentUser by authFlow.collectAsStateWithLifecycle(initialValue = auth?.currentUser)
    LaunchedEffect(currentUser?.uid) {
        val u = currentUser
        if (u != null) {
            val db = runCatching {
                val databaseId = context.getString(R.string.firestore_database_id)
                FirebaseFirestore.getInstance(databaseId)
            }.getOrNull()
            vm.bindOnlineSession(u.uid, u.displayName, db)
        } else {
            vm.bindOnlineSession(null, null, null)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, vm) {
        onBindViewModel(vm)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> vm.onAppPaused()
                Lifecycle.Event.ON_RESUME -> vm.onAppResumed()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            onBindViewModel(null)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val screen by vm.currentScreen.collectAsStateWithLifecycle()
    val shopInitialTab by vm.shopInitialTab.collectAsStateWithLifecycle()
    val selectedMode by vm.selectedMode.collectAsStateWithLifecycle()
    val selectedArena by vm.selectedArena.collectAsStateWithLifecycle()
    val isPaused by vm.isPaused.collectAsStateWithLifecycle()
    val hud by vm.hudSnapshot.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val profileState by vm.profileState.collectAsStateWithLifecycle()
    val localLeaderboardState by vm.localLeaderboardState.collectAsStateWithLifecycle()
    val globalLeaderboardState by vm.leaderboardState.collectAsStateWithLifecycle()
    val publicRoomsState by vm.publicRoomsState.collectAsStateWithLifecycle()
    val activeRoom by vm.activeRoomState.collectAsStateWithLifecycle()
    val roomPlayers by vm.roomPlayersState.collectAsStateWithLifecycle()
    val countdownSeconds by vm.countdownSeconds.collectAsStateWithLifecycle()
    val mpBusy by vm.multiplayerBusy.collectAsStateWithLifecycle()
    val statusMessage by vm.statusMessage.collectAsStateWithLifecycle()

    val btLobby by vm.btLobbyState.collectAsStateWithLifecycle()
    val btPaired by vm.btPairedDevices.collectAsStateWithLifecycle()
    val btDiscovered by vm.btDiscoveredDevices.collectAsStateWithLifecycle()
    val btScanning by vm.btIsScanning.collectAsStateWithLifecycle()
    val btConnecting by vm.btIsConnecting.collectAsStateWithLifecycle()
    val onlineUserId by vm.onlineUserId.collectAsStateWithLifecycle()
    val pendingInviteCode by vm.pendingInviteRoomCode.collectAsStateWithLifecycle()

    LaunchedEffect(deepLinkUri) {
        if (deepLinkUri != null) {
            vm.handleDeepLink(deepLinkUri)
            onDeepLinkConsumed()
        }
    }

    val profile = (profileState as? UiState.Success)?.data

    val triggerGoogleSignIn: () -> Unit = {
        onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                vm.showStatusMessage("Google account linked for cloud sync")
            },
            onAuthError = { msg ->
                vm.showStatusMessage(msg)
            },
            scope = scope,
        )
    }

    LaunchedEffect(statusMessage) {
        if (statusMessage != null) {
            delay(3200L)
            vm.clearStatusMessage()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (screen) {
            AppScreen.MAIN_MENU -> MainMenuScreen(
                renderer = vm.renderer,
                profile = profile,
                selectedMode = selectedMode,
                selectedArena = selectedArena,
                lastDailyRewardAtMs = settings.lastDailyRewardAtMs,
                onSelectMode = vm::selectMode,
                onSelectArena = vm::selectArena,
                onPlayClick = vm::startSinglePlayerGame,
                onClaimDailyReward = vm::claimDailyReward,
                onOpenScreen = vm::openScreen,
                onOpenShop = vm::openShop,
                onStatusMessage = vm::showStatusMessage,
            )

            AppScreen.PLAYING -> GameplayScreen(
                renderer = vm.renderer,
                hud = hud,
                mode = selectedMode,
                isPaused = isPaused,
                floatingJoystick = settings.floatingJoystick,
                hapticsEnabled = settings.hapticsEnabled,
                onSteerAngle = vm::setSteerAngle,
                onBoostHeld = vm::setBoostHeld,
                onTogglePause = vm::togglePause,
                onRestart = vm::restartMatch,
                onExitToMenu = vm::navigateToMenu,
            )

            AppScreen.SHOP -> ShopScreen(
                renderer = vm.renderer,
                profile = profile,
                onSelectSkin = vm::equipOrBuySkin,
                onSelectEye = vm::equipOrBuyEye,
                onSelectAccessory = vm::equipOrBuyAccessory,
                onSelectTrail = vm::equipOrBuyTrail,
                onBack = vm::navigateToMenu,
                initialTab = shopInitialTab,
            )

            AppScreen.MULTIPLAYER -> MultiplayerScreen(
                onlineUserId = onlineUserId,
                pendingInviteCode = pendingInviteCode,
                onConsumeInviteCode = vm::clearPendingInviteRoomCode,
                btLobby = btLobby,
                btPairedDevices = btPaired,
                btDiscoveredDevices = btDiscovered,
                btScanning = btScanning,
                btConnecting = btConnecting,
                btSupported = vm.isBluetoothSupported(),
                btEnabled = vm.isBluetoothEnabled(),
                btHasPermissions = vm.hasBluetoothPermissions(),
                btRequiredPermissions = vm.btRequiredPermissions(),
                onRefreshBtDevices = vm::refreshBluetoothDevices,
                onStartBtScan = vm::startBluetoothScan,
                onHostBtArena = vm::hostBluetoothArena,
                onJoinBtDevice = vm::joinBluetoothDevice,
                onUpdateBtArena = vm::updateBluetoothArenaSettings,
                onToggleBtReady = vm::toggleBluetoothReady,
                onStartBtMatch = vm::startBluetoothMatch,
                onLeaveBtSession = vm::leaveBluetoothSession,
                activeRoom = activeRoom,
                roomPlayers = roomPlayers,
                publicRoomsState = publicRoomsState,
                countdownSeconds = countdownSeconds,
                busy = mpBusy,
                onSignInOnline = triggerGoogleSignIn,
                onQuickMatch = vm::quickMatchmaking,
                onCreatePrivateRoom = vm::createPrivateRoom,
                onJoinRoomCode = vm::joinRoomByCode,
                onToggleReady = vm::toggleReadyInRoom,
                onChangeRoomArena = vm::changeRoomArena,
                onStartMatch = vm::hostStartMultiplayerMatch,
                onLeaveRoom = vm::leaveActiveRoom,
                onBack = vm::navigateToMenu,
                onStatusMessage = vm::showStatusMessage,
            )

            AppScreen.PROFILE_LEADERBOARD -> ProfileLeaderboardScreen(
                currentUserId = onlineUserId ?: profile?.userId ?: "local_player",
                isSignedInOnline = onlineUserId != null,
                profile = profile,
                localLeaderboardState = localLeaderboardState,
                globalLeaderboardState = globalLeaderboardState,
                onUpdateName = vm::updatePlayerName,
                onSignInOnline = triggerGoogleSignIn,
                onSignOut = {
                    signOutUser(credentialManager, scope)
                    vm.showStatusMessage("Switched to offline profile")
                },
                onBack = vm::navigateToMenu,
            )

            AppScreen.SETTINGS -> SettingsScreen(
                settings = settings,
                onMusicVolumeChange = vm::setMusicVolume,
                onSfxVolumeChange = vm::setSfxVolume,
                onQualityChange = vm::setGraphicsQuality,
                onDifficultyChange = vm::setAiDifficulty,
                onFloatingJoystickChange = vm::setFloatingJoystick,
                onHapticsChange = vm::setHapticsEnabled,
                onBack = vm::navigateToMenu,
            )
        }

        if (statusMessage != null) {
            Snackbar(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .safeDrawingPadding()
                    .padding(16.dp),
            ) {
                Text(statusMessage!!)
            }
        }
    }
}
