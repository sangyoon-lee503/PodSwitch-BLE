package com.podswitch

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import com.podswitch.core.*
import com.podswitch.platform.AndroidBluetoothConnector
import java.time.Duration
import android.app.Application
import android.os.Looper
import com.podswitch.ui.ConfigActivity
import com.podswitch.platform.BleScanner
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LauncherTest {
    @Test fun presencePreferenceIsOnByDefaultAndPersistsIndependently() {
        val app: Application = RuntimeEnvironment.getApplication()
        val store = com.podswitch.platform.AndroidSettingsStore(app)
        val defaults = store.currentConfig()
        assertTrue(defaults.checkPresence)
        assertFalse(defaults.enabled)
        assertEquals(Mode.ASK, defaults.mode)
        assertEquals(setOf(Category.MEDIA), defaults.enabledCategories)
        kotlinx.coroutines.runBlocking { store.setPresenceCheck(false) }
        val reopened = com.podswitch.platform.AndroidSettingsStore(app)
        assertEquals(defaults.copy(checkPresence = false), reopened.currentConfig())
        kotlinx.coroutines.runBlocking { reopened.setPresenceCheck(true) }
        assertEquals(defaults, store.currentConfig())
    }

    @Test fun openTestLauncherAndCheckNearbyPermissions() {
        val app: Application = RuntimeEnvironment.getApplication()
        assertEquals("com.podswitch.blefork", app.packageName)
        val intent = requireNotNull(app.packageManager.getLaunchIntentForPackage(app.packageName))
        assertEquals(ConfigActivity::class.java.name, intent.component?.className)
        shadowOf(app).denyPermissions(Manifest.permission.BLUETOOTH_SCAN)
        assertFalse(BleScanner.allowed(app))
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.POST_NOTIFICATIONS)
        val activity = Robolectric.buildActivity(ConfigActivity::class.java, intent).setup()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("PodSwitch BLE", activity.get().title.toString())
        assertTrue(BleScanner.allowed(activity.get()))
        assertTrue(activity.get().window.decorView.isShown)
        activity.pause().stop().destroy()
    }

    @Test fun androidScannerUsesAddressOnlyAndClosesOnDeadline() {
        val app: Application = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        val adapter = requireNotNull(app.getSystemService(BluetoothManager::class.java)).adapter
        shadowOf(adapter).setState(BluetoothAdapter.STATE_ON)
        val radio = shadowOf(requireNotNull(adapter.bluetoothLeScanner))
        val real = BleScanner(app, AndroidBluetoothConnector(app))
        val target = Candidate("AA:BB:CC:DD:EE:FF", "Fixture")
        val scanner = object: Scanner by real {
            override fun target(id: String) = target
        }
        val events = mutableListOf<Trace>()
        val gate = Presence(scanner) { events.add(it) }
        gate.check("key") { fail("unexpected hit") }
        val filters = radio.activeScans.single().scanFilters()
        assertEquals(1, filters.size)
        assertTrue(filters.any { it.deviceAddress == target.address })
        assertNull(filters.single().deviceName)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1799))
        assertEquals(1, radio.activeScans.size)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1))
        assertTrue(radio.activeScans.isEmpty())
        assertEquals(listOf(Trace.START, Trace.TIMEOUT), events)
    }
}
