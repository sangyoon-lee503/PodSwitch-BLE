package com.podswitch.ui

import android.Manifest
import com.podswitch.core.Candidate
import com.podswitch.platform.SignalProbe
import androidx.lifecycle.Lifecycle
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import com.podswitch.core.Trace
import com.podswitch.platform.BleScanner
import com.podswitch.platform.Diagnostics
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier

/** Launcher activity hosting [ConfigScreen] and requesting runtime permissions. */
class ConfigActivity : ComponentActivity() {

    private val probe by lazy { SignalProbe(this) }
    private val viewModel: ConfigViewModel by viewModels()

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            viewModel.refreshDevices()
            if (!BleScanner.allowed(this)) Diagnostics.record(Trace.DENIED)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestRuntimePermissions()

        setContent {
            PodSwitchTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val state by viewModel.uiState.collectAsState()
                    ConfigScreen(
                        state = state,
                        probeState = probe.state.value,
                        onProbe = {
                            if (lifecycle.currentState == Lifecycle.State.RESUMED) {
                                val current = viewModel.uiState.value
                                val picked = current.bondedDevices.singleOrNull {
                                    it.token == current.config.targetDeviceId
                                }
                                probe.start(picked?.let { Candidate(it.address, it.name) })
                            }
                        },
                        onEnabledChange = viewModel::setEnabled,
                        onPresenceChange = viewModel::setPresenceCheck,
                        onModeChange = viewModel::setMode,
                        onCategoryChange = viewModel::setCategoryEnabled,
                        onDeviceSelect = { probe.reset(); viewModel.selectDevice(it) },
                        onOpenBatterySettings = ::openBatterySettings,
                    )
                }
            }
        }
    }

    override fun onPause() {
        probe.cancel()
        super.onPause()
    }

    override fun onStop() {
        probe.cancel()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshDevices()
    }

    private fun requestRuntimePermissions() {
        val needed = buildList {
            add(Manifest.permission.BLUETOOTH_CONNECT)
            add(Manifest.permission.BLUETOOTH_SCAN)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        permissionLauncher.launch(needed.toTypedArray())
    }

    private fun openBatterySettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        )
        startActivity(intent)
    }
}
