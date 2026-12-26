package com.example

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.TrackingStatus
import com.example.ui.navigation.DhadakApp
import com.example.ui.screens.LockScreenWorkoutView
import com.example.ui.theme.DhadakTheme
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory((application as DhadakApplication).container)
    }

    private val isDeviceLocked = MutableStateFlow(false)

    private val screenLockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateKeyguardLockState()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        updateKeyguardLockState()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            this,
            screenLockReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        setContent {
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()
            val liveState by viewModel.liveTrackingState.collectAsStateWithLifecycle()
            val isLocked by isDeviceLocked.collectAsStateWithLifecycle()
            val isRecording = liveState.status != TrackingStatus.IDLE
            val allowOverLockScreen = prefs.showOnLockScreenEnabled && isRecording

            LaunchedEffect(allowOverLockScreen) {
                applyShowWhenLocked(allowOverLockScreen)
            }

            DhadakTheme(themeMode = prefs.themeMode) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Keep DhadakApp in composition across lock/unlock to preserve nav and screen state,
                    // while hiding its pixels, pointer targets, and accessibility semantics when locked.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (isLocked) {
                                    Modifier
                                        .alpha(0f)
                                        .clearAndSetSemantics {}
                                        .pointerInput(Unit) {
                                            awaitPointerEventScope {
                                                while (true) {
                                                    awaitPointerEvent(PointerEventPass.Initial)
                                                        .changes
                                                        .forEach { it.consume() }
                                                }
                                            }
                                        }
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        DhadakApp(viewModel = viewModel)
                    }

                    if (isLocked) {
                        // Opaque backdrop in the Activity window guarantees zero peek-through.
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background)
                                .pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            awaitPointerEvent(PointerEventPass.Initial)
                                                .changes
                                                .forEach { it.consume() }
                                        }
                                    }
                                }
                        )

                        // Full-screen Dialog sits in a window above any open AlertDialog or ModalBottomSheet.
                        Dialog(
                            onDismissRequest = {},
                            properties = DialogProperties(
                                dismissOnBackPress = false,
                                dismissOnClickOutside = false,
                                usePlatformDefaultWidth = false,
                                decorFitsSystemWindows = false
                            )
                        ) {
                            val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
                            SideEffect {
                                dialogWindow?.let { win ->
                                    WindowCompat.setDecorFitsSystemWindows(win, false)
                                    win.setDimAmount(0f)
                                    win.setBackgroundDrawableResource(android.R.color.transparent)
                                    win.setLayout(
                                        WindowManager.LayoutParams.MATCH_PARENT,
                                        WindowManager.LayoutParams.MATCH_PARENT
                                    )
                                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
                                        @Suppress("DEPRECATION")
                                        if (allowOverLockScreen) {
                                            win.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
                                        } else {
                                            win.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
                                        }
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.background)
                                    .pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                awaitPointerEvent(PointerEventPass.Initial)
                                                    .changes
                                                    .forEach { it.consume() }
                                            }
                                        }
                                    }
                            ) {
                                if (allowOverLockScreen) {
                                    LockScreenWorkoutView(
                                        state = liveState,
                                        unitSystem = prefs.unitSystem
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateKeyguardLockState()
    }

    override fun onPause() {
        super.onPause()
        updateKeyguardLockState()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        updateKeyguardLockState()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenLockReceiver) }
        super.onDestroy()
    }

    private fun updateKeyguardLockState() {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        isDeviceLocked.value = km?.isKeyguardLocked == true
    }

    private fun applyShowWhenLocked(show: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(show)
        } else {
            @Suppress("DEPRECATION")
            if (show) {
                window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            }
        }
    }
}
