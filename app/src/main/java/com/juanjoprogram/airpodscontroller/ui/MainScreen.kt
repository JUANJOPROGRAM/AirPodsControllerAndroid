package com.juanjoprogram.airpodscontroller.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsDevice
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode

internal enum class MainTab(@param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    HOME(R.string.tab_home, R.drawable.ic_headphones),
    SOUND(R.string.tab_sound, R.drawable.ic_tab_sound),
    FIND(R.string.tab_find, R.drawable.ic_tab_find),
    SETTINGS(R.string.tab_settings, R.drawable.ic_tab_settings),
}

@Composable
internal fun MainContent(
    state: AirPodsUiState,
    logLines: List<String>,
    canDrawOverlays: Boolean,
    onRequestPermission: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onConnect: () -> Unit,
    onRetry: () -> Unit,
    onRunDiagnostics: () -> Unit,
    onSelectMode: (ListeningMode) -> Unit,
    onSelectDevice: (AirPodsDevice) -> Unit,
    onRequestOverlay: () -> Unit,
    onShareReport: () -> Unit,
    initialTab: MainTab = MainTab.HOME,
) {
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    val saved = rememberSaveableStateHolder()
    val backdrop = rememberGlassBackdrop()
    val clarity = LocalContext.current.glassSettings.clarity.collectAsStateWithLifecycle()
    val navigation = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
    val padding = PaddingValues(bottom = navigation + GlassTabBarSpace)

    BackHandler(enabled = tab != MainTab.HOME) { tab = MainTab.HOME }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AirPodsColors.Background),
    ) {
        Box(Modifier.fillMaxSize().glassSource(backdrop)) {
            AnimatedContent(
                targetState = tab,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                label = "tab",
            ) { current ->
                saved.SaveableStateProvider(current) {
                    when (current) {
                        MainTab.HOME -> HomeTab(
                            state = state,
                            contentPadding = padding,
                            onRequestPermission = onRequestPermission,
                            onOpenBluetoothSettings = onOpenBluetoothSettings,
                            onConnect = onConnect,
                            onRetry = onRetry,
                            onRunDiagnostics = onRunDiagnostics,
                            onSelectMode = onSelectMode,
                        )
                        MainTab.SOUND -> SoundTab(state, padding)
                        MainTab.FIND -> FindTab(state, padding)
                        MainTab.SETTINGS -> SettingsTab(
                            state = state,
                            logLines = logLines,
                            canDrawOverlays = canDrawOverlays,
                            contentPadding = padding,
                            onSelectDevice = onSelectDevice,
                            onRequestOverlay = onRequestOverlay,
                            onRunDiagnostics = onRunDiagnostics,
                            onShareReport = onShareReport,
                        )
                    }
                }
            }
        }
        GlassTabBar(
            tabs = MainTab.entries,
            selected = tab,
            backdrop = backdrop,
            clarity = { clarity.value },
            onSelect = { tab = it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
        )
    }
}
