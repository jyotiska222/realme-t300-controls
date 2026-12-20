package com.jyotiska.t300control

import android.Manifest
import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.bluetooth.BluetoothAdapter
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon as AndroidIcon
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jyotiska.t300control.protocol.AppThemeMode
import com.jyotiska.t300control.protocol.BondedBtDevice
import com.jyotiska.t300control.protocol.ConnectionStatus
import com.jyotiska.t300control.protocol.T300State
import com.jyotiska.t300control.tile.T300AncTileService
import com.jyotiska.t300control.ui.T300ViewModel
import com.jyotiska.t300control.ui.screens.ButtonSettingsScreen
import com.jyotiska.t300control.ui.screens.EqStudioScreen
import com.jyotiska.t300control.ui.screens.MainDeviceScreen
import com.jyotiska.t300control.ui.theme.T300ControlTheme
import com.jyotiska.t300control.ui.theme.T300Palette
import com.jyotiska.t300control.widget.T300BarWidgetReceiver
import com.jyotiska.t300control.widget.T300CompactWidgetReceiver
import com.jyotiska.t300control.widget.T300DashboardWidgetReceiver
import com.jyotiska.t300control.widget.T300SquareWidgetReceiver

private enum class AppRoute {
    MAIN,
    EQ_STUDIO,
    BUTTON_SETTINGS
}

class MainActivity : ComponentActivity() {
    private val viewModel: T300ViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val bondedDevices by viewModel.bondedDevices.collectAsStateWithLifecycle()

            T300ControlTheme(
                themeMode = state.themeMode,
                useDynamicColors = state.useDynamicColors
            ) {
                T300RootScreen(
                    state = state,
                    bondedDevices = bondedDevices,
                    viewModel = viewModel
                )
            }
        }
    }
}

@Composable
private fun T300RootScreen(
    state: T300State,
    bondedDevices: List<BondedBtDevice>,
    viewModel: T300ViewModel
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val heroPlayId by viewModel.heroPlayId.collectAsStateWithLifecycle()
    val heroCompletedPlayId by viewModel.heroCompletedPlayId.collectAsStateWithLifecycle()

    var currentRoute by rememberSaveable { mutableStateOf(AppRoute.MAIN) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showDevicePicker by remember { mutableStateOf(false) }
    var showWidgetsDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = currentRoute != AppRoute.MAIN) {
        currentRoute = AppRoute.MAIN
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.all { it }) {
            viewModel.refreshBondedDevices()
            viewModel.refresh()
        }
    }

    val btEnableLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refresh()
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            btPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN
                )
            )
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onForegroundChanged(true)
                Lifecycle.Event.ON_STOP -> viewModel.onForegroundChanged(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    navigationIcon = {
                        if (currentRoute != AppRoute.MAIN) {
                            IconButton(onClick = { currentRoute = AppRoute.MAIN }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back"
                                )
                            }
                        }
                    },
                    title = {
                        when (currentRoute) {
                            AppRoute.MAIN -> Column {
                                Text(
                                    text = state.deviceName,
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                ConnectionStatusPill(
                                    status = state.connectionStatus
                                )
                            }
                            AppRoute.EQ_STUDIO -> Text(
                                text = "EQ mode",
                                style = MaterialTheme.typography.titleLarge
                            )
                            AppRoute.BUTTON_SETTINGS -> Text(
                                text = "Button settings",
                                style = MaterialTheme.typography.titleLarge
                            )
                        }
                    },
                    actions = {
                        if (currentRoute == AppRoute.MAIN) {
                            Surface(
                                onClick = { viewModel.refresh() },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                ),
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    SpinningRefreshIcon(spinning = state.isRefreshing)
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Box {
                                Surface(
                                    onClick = { showOverflowMenu = true },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                    ),
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreVert,
                                            contentDescription = "More options",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = showOverflowMenu,
                                    onDismissRequest = { showOverflowMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Home screen widgets") },
                                        leadingIcon = { Icon(Icons.Rounded.Widgets, null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            showWidgetsDialog = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Control Center tile") },
                                        leadingIcon = { Icon(Icons.Rounded.Tune, null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            requestAddQuickSettingsTile(context)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Switch device") },
                                        leadingIcon = { Icon(Icons.Rounded.Devices, null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            viewModel.refreshBondedDevices()
                                            showDevicePicker = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Theme") },
                                        leadingIcon = { Icon(Icons.Rounded.Palette, null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            showThemeDialog = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Device details") },
                                        leadingIcon = { Icon(Icons.Rounded.Info, null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            showInfoDialog = true
                                        }
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                    }
                )

                if (state.pendingCommand || state.isRefreshing) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedVisibility(visible = !state.isConnected && currentRoute == AppRoute.MAIN) {
                ConnectionBanner(
                    state = state,
                    onRequestPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            btPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.BLUETOOTH_CONNECT,
                                    Manifest.permission.BLUETOOTH_SCAN
                                )
                            )
                        }
                    },
                    onEnableBluetooth = {
                        btEnableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                    },
                    onOpenBtSettings = {
                        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                    },
                    onReconnect = { viewModel.refresh() }
                )
            }

            Crossfade(
                targetState = currentRoute,
                animationSpec = tween(180),
                label = "route_crossfade",
                modifier = Modifier.weight(1f)
            ) { route ->
                when (route) {
                    AppRoute.MAIN -> MainDeviceScreen(
                        state = state,
                        heroPlayId = heroPlayId,
                        heroCompletedPlayId = heroCompletedPlayId,
                        onHeroAnimationFinished = viewModel::markHeroAnimationCompleted,
                        onSelectNoiseMode = viewModel::setNoiseMode,
                        onOpenEqScreen = { currentRoute = AppRoute.EQ_STUDIO },
                        onToggleSpatialAudio = viewModel::setSpatialAudio,
                        onToggleVolumeBoost = viewModel::setVolumeBoost,
                        onToggleGameMode = viewModel::setGameMode,
                        onToggleFindBuds = { viewModel.setFindEarbuds(!state.isFindingEarbuds) },
                        onOpenButtonSettings = { currentRoute = AppRoute.BUTTON_SETTINGS },
                        onCalibrateCaseBattery = viewModel::calibrateCaseBattery
                    )
                    AppRoute.EQ_STUDIO -> EqStudioScreen(
                        state = state,
                        onSelectEqPreset = viewModel::setEqPreset,
                        onUpdateCustomBand = viewModel::updateCustomEqBand,
                        onApplyCustomEq = viewModel::applyCustomEq,
                        onUpdateBassLevel = viewModel::updateBassLevel
                    )
                    AppRoute.BUTTON_SETTINGS -> ButtonSettingsScreen(
                        state = state,
                        onUpdateMapping = viewModel::updateKeyMapping
                    )
                }
            }
        }
    }

    if (showDevicePicker) {
        ModalBottomSheet(onDismissRequest = { showDevicePicker = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Bluetooth devices",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Choose your paired realme Buds T300",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))

                if (bondedDevices.isEmpty()) {
                    Text(
                        text = "No paired devices found. Pair your earbuds in Android Bluetooth settings first.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    bondedDevices.forEach { dev ->
                        val isCurrent = dev.mac.equals(state.macAddress, ignoreCase = true)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    viewModel.selectDevice(dev)
                                    showDevicePicker = false
                                },
                            shape = RoundedCornerShape(16.dp),
                            color = if (isCurrent) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Headphones,
                                    contentDescription = null,
                                    tint = if (isCurrent) MaterialTheme.colorScheme.onSecondaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = dev.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = dev.mac,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (isCurrent) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    if (showWidgetsDialog) {
        AlertDialog(
            onDismissRequest = { showWidgetsDialog = false },
            title = { Text("Home screen widgets") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    WidgetPinItem(
                        title = "Compact pill (2×1)",
                        subtitle = "L/R/Case battery & ANC cycle",
                        onPin = { pinWidget(context, T300CompactWidgetReceiver::class.java, "Compact 2×1") }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    WidgetPinItem(
                        title = "Square card (2×2)",
                        subtitle = "Battery bars & 3-way Noise control",
                        onPin = { pinWidget(context, T300SquareWidgetReceiver::class.java, "Square 2×2") }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    WidgetPinItem(
                        title = "Control bar (4×1)",
                        subtitle = "Battery, 3-way ANC, Game & Sync",
                        onPin = { pinWidget(context, T300BarWidgetReceiver::class.java, "Control bar 4×1") }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    WidgetPinItem(
                        title = "Dashboard (4×2)",
                        subtitle = "Full controls + Ring earbuds",
                        onPin = { pinWidget(context, T300DashboardWidgetReceiver::class.java, "Dashboard 4×2") }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    WidgetPinItem(
                        title = "Control Center tile",
                        subtitle = "3-stage tile: ANC → Off → Transparency",
                        onPin = { requestAddQuickSettingsTile(context) }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showWidgetsDialog = false }) { Text("Done") }
            }
        )
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text("Theme") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        AppThemeMode.entries.forEachIndexed { idx, mode ->
                            SegmentedButton(
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = idx,
                                    count = AppThemeMode.entries.size
                                ),
                                selected = state.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Dynamic color", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Match system wallpaper palette",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = state.useDynamicColors,
                                onCheckedChange = viewModel::setUseDynamicColors
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) { Text("OK") }
            }
        )
    }

    if (showInfoDialog) {
        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            title = { Text("Device details") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DetailLine("Device", state.deviceName)
                    DetailLine("MAC", state.macAddress)
                    DetailLine("Left FW", state.firmware.leftVersion)
                    DetailLine("Right FW", state.firmware.rightVersion)
                    DetailLine("Case version", state.firmware.caseVersion)
                }
            },
            confirmButton = {
                TextButton(onClick = { showInfoDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun ConnectionStatusPill(status: ConnectionStatus) {
    val (bg, fg, dot, label) = when (status) {
        ConnectionStatus.CONNECTED -> Quad(
            T300Palette.ConnectedBadgeBg,
            T300Palette.ConnectedBadgeFg,
            T300Palette.ConnectedBadgeFg,
            "Connected"
        )
        ConnectionStatus.CONNECTING -> Quad(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            MaterialTheme.colorScheme.primary,
            "Connecting..."
        )
        ConnectionStatus.PERMISSION_REQUIRED -> Quad(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.error,
            "Permission required"
        )
        ConnectionStatus.BLUETOOTH_OFF -> Quad(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.outline,
            "Bluetooth off"
        )
        else -> Quad(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.outline,
            "Disconnected"
        )
    }

    Surface(
        shape = CircleShape,
        color = bg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dot)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = fg,
                maxLines = 1
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun ConnectionBanner(
    state: T300State,
    onRequestPermission: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onOpenBtSettings: () -> Unit,
    onReconnect: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        // FlowRow: on a narrow phone / big font the buttons drop to their own line.
        androidx.compose.foundation.layout.FlowRow(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Bluetooth,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = state.statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            when (state.connectionStatus) {
                ConnectionStatus.PERMISSION_REQUIRED -> {
                    FilledTonalButton(onClick = onRequestPermission) { Text("Allow") }
                }
                ConnectionStatus.BLUETOOTH_OFF -> {
                    FilledTonalButton(onClick = onEnableBluetooth) { Text("Turn on") }
                }
                ConnectionStatus.CONNECTING -> Unit
                else -> {
                    TextButton(onClick = onOpenBtSettings) { Text("BT") }
                    FilledTonalButton(onClick = onReconnect) { Text("Connect") }
                }
            }
        }
    }
}

@Composable
private fun SpinningRefreshIcon(spinning: Boolean) {
    // The infinite transition only exists while a refresh is running (it used to tick forever),
    // and the rotation is applied in a graphicsLayer so it never triggers recomposition.
    if (spinning) {
        val transition = rememberInfiniteTransition(label = "refresh_spin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
            label = "spin"
        )
        Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = "Refreshing",
            modifier = Modifier
                .size(20.dp)
                .graphicsLayer { rotationZ = angle }
        )
    } else {
        Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = "Refresh",
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun WidgetPinItem(title: String, subtitle: String, onPin: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FilledTonalButton(onClick = onPin, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
            Icon(Icons.AutoMirrored.Rounded.AddToHomeScreen, null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Add")
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = value, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
    }
}

private fun pinWidget(context: Context, receiverClass: Class<*>, label: String) {
    val manager = AppWidgetManager.getInstance(context)
    val provider = ComponentName(context, receiverClass)
    if (manager.isRequestPinAppWidgetSupported) {
        manager.requestPinAppWidget(provider, null, null)
    } else {
        Toast.makeText(
            context,
            "Long-press your home screen and add '$label' from Widgets",
            Toast.LENGTH_LONG
        ).show()
    }
}

private fun requestAddQuickSettingsTile(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val statusBarManager = context.getSystemService(StatusBarManager::class.java)
        if (statusBarManager != null) {
            statusBarManager.requestAddTileService(
                ComponentName(context, T300AncTileService::class.java),
                context.getString(R.string.tile_anc_label),
                AndroidIcon.createWithResource(context, R.drawable.ic_widget_anc),
                context.mainExecutor
            ) { resultCode ->
                val msg = when (resultCode) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                        "Control Center tile added"
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                        "Control Center tile is already added"
                    else -> null
                }
                if (msg != null) {
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
            return
        }
    }
    Toast.makeText(
        context,
        "Open Quick Settings, tap Edit, and drag 'Buds T300' into your tiles",
        Toast.LENGTH_LONG
    ).show()
}
