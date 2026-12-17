package com.podswitch

import android.Manifest
import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.os.Looper
import android.os.SystemClock
import com.podswitch.core.*
import com.podswitch.platform.AndroidBluetoothConnector
import com.podswitch.platform.BleScanner
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config as TestConfig

@RunWith(RobolectricTestRunner::class)
@TestConfig(sdk = [35])
class AutoExtendedTest : SettingsStore, BluetoothConnector, NotificationPresenter {
    private val chosen = "fixture"
    private val target = Candidate("AA:BB:CC:DD:EE:FF", null)
    private val trace = mutableListOf<Trace>()
    private val requests = mutableListOf<String>()
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val adapter get() = requireNotNull(app.getSystemService(BluetoothManager::class.java)).adapter
    private val scans get() = shadowOf(requireNotNull(adapter.bluetoothLeScanner)).activeScans
    private val loop get() = shadowOf(Looper.getMainLooper())
    private lateinit var coordinator: Coordinator
    override fun currentConfig() = Config(true, Mode.STEAL, setOf(Category.MEDIA), chosen)
    override fun isPaired(targetDeviceId: String) = targetDeviceId == chosen
    override fun isActiveOutput(targetDeviceId: String) = false
    override fun connect(targetDeviceId: String) = fail("manual path")
    override fun connectOnce(targetDeviceId: String, valid: () -> Boolean): Boolean {
        assertTrue(valid()); requests += targetDeviceId; return true
    }
    override fun showAsk() = fail("ask path")
    override fun clearAsk() {}
    private fun play(): ScanCallback {
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        shadowOf(adapter).setState(BluetoothAdapter.STATE_ON)
        val real = BleScanner(app, AndroidBluetoothConnector(app))
        val scanner = object: Scanner by real {
            override fun target(id: String) = if (id == chosen) this@AutoExtendedTest.target else null
        }
        coordinator = Coordinator(this, this, this, Presence(scanner) { trace += it }) { true }
        coordinator.handle(SwitchEvent.AudioStarted(Category.MEDIA))
        val scan = scans.single()
        val settings = requireNotNull(scan.scanSettings())
        assertFalse(settings.legacy)
        assertEquals(BluetoothDevice.PHY_LE_1M, settings.phy)
        assertEquals(target.address, scan.scanFilters().single().deviceAddress)
        return requireNotNull(scan.scanCallback())
    }
    private fun report(cb: ScanCallback, address: String = target.address) {
        val r = ScanResult(adapter.getRemoteDevice(address), 0, BluetoothDevice.PHY_LE_1M,
            BluetoothDevice.PHY_LE_2M, 1, ScanResult.TX_POWER_NOT_PRESENT, -85, 0, null,
            SystemClock.elapsedRealtimeNanos())
        assertFalse(r.isLegacy)
        cb.onScanResult(1, r)
    }
    @Test fun extendedWithoutNameRequestsExactlyOnce() {
        val cb = play()
        loop.idleFor(Duration.ofMillis(210))
        report(cb); report(cb)
        loop.idleFor(Duration.ofSeconds(5))
        assertEquals(listOf(chosen), requests)
        assertEquals(listOf(Trace.START, Trace.HIT, Trace.ACCEPTED), trace)
        assertTrue(scans.isEmpty())
    }
    @Test fun onlyOtherDevicesUntilDeadline() {
        val cb = play()
        report(cb, "88:77:66:55:44:33")
        loop.idleFor(Duration.ofMillis(1800))
        report(cb); loop.idle()
        assertEquals(listOf(Trace.START, Trace.TIMEOUT), trace)
        assertTrue(scans.isEmpty()); assertTrue(requests.isEmpty())
    }
    @Test fun stopBeatsQueuedExtendedResult() {
        val cb = play()
        report(cb)
        coordinator.handle(SwitchEvent.AudioStopped)
        loop.idleFor(Duration.ofSeconds(3))
        assertEquals(listOf(Trace.START, Trace.CANCEL), trace)
        assertTrue(scans.isEmpty()); assertTrue(requests.isEmpty())
    }
}
