@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
@file:Suppress("DEPRECATION", "UNCHECKED_CAST")
package com.podswitch

import android.Manifest
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.platform.WindowRecomposerFactory
import androidx.compose.ui.platform.WindowRecomposerPolicy
import kotlinx.coroutines.*
import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.*
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.*
import androidx.lifecycle.ViewModelProvider
import com.podswitch.ui.*
import com.podswitch.platform.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.android.controller.ActivityController
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ko-rKR")
class SignalButtonTest {
    // Supply a fresh Compose frame clock per simulated Activity so Robolectric
    // does not reuse a Choreographer tied to a previous test's paused Looper.
    private val clock = BroadcastFrameClock()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + clock)
    private val recomposer = Recomposer(scope.coroutineContext)
    private val factory = WindowRecomposerFactory { recomposer }
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private lateinit var host: ActivityController<ConfigActivity>
    private lateinit var adapter: BluetoothAdapter
    private val scans get() = shadowOf(requireNotNull(adapter.bluetoothLeScanner)).activeScans
    private val loop get() = shadowOf(Looper.getMainLooper())
    private val address = "AA:BB:CC:DD:EE:FF"
    private val random = "88:77:66:55:44:33"
    private val label = "Fixture"
    private fun advance(ms: Long) = loop.idleFor(Duration.ofMillis(ms))
    private fun root(v: View): RootForTest? {
        if (v is RootForTest) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) root(v.getChildAt(i))?.let { return it }
        return null
    }
    private fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap { all(it) }
    private fun nodes(): List<SemanticsNode> {
        val r = requireNotNull(root(host.get().window.decorView))
        r.measureAndLayoutForTest()
        return all(r.semanticsOwner.rootSemanticsNode)
    }
    private fun text(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.Text)
        ?.joinToString { it.text }.orEmpty()
    private fun read(expected: String) {
        repeat(6) {
            loop.idle()
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            clock.sendFrame(SystemClock.elapsedRealtimeNanos())
            advance(35)
        }
        val ui = nodes().joinToString("|") { text(it) }
        assertTrue("expected $expected, rendered $ui", ui.contains(expected))
    }
    private fun click(label: String = "버즈 신호 확인") {
        val button = nodes().single { text(it) == label }
        assertTrue(requireNotNull(button.config[SemanticsActions.OnClick].action).invoke())
    }
    private fun send(callback: ScanCallback, addr: String, name: String? = null,
                     stamp: Long = SystemClock.elapsedRealtimeNanos()) {
        val record = name?.let {
            val bytes = it.toByteArray()
            ScanRecord::class.java.getDeclaredMethod("parseFromBytes", ByteArray::class.java)
                .invoke(null, byteArrayOf((bytes.size+1).toByte(), 9) + bytes + byteArrayOf(0)) as ScanRecord
        }
        callback.onScanResult(1, ScanResult(adapter.getRemoteDevice(addr), record, -100, stamp))
    }
    @Before fun openLauncher() {
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.POST_NOTIFICATIONS)
        adapter = requireNotNull(app.getSystemService(BluetoothManager::class.java)).adapter
        shadowOf(adapter).setState(BluetoothAdapter.STATE_ON)
        val intent = requireNotNull(app.packageManager.getLaunchIntentForPackage(app.packageName))
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        host = WindowRecomposerPolicy.withFactory(factory) {
            Robolectric.buildActivity(ConfigActivity::class.java, intent).setup()
        }
        host.windowFocusChanged(true)
        advance(150)
        val vm = ViewModelProvider(host.get())[ConfigViewModel::class.java]
        // Replace only the hardware-dependent bonded list and selection in the launcher fixture.
        val state = ConfigViewModel::class.java.getDeclaredField("_uiState")
            .apply { isAccessible = true }.get(vm) as MutableStateFlow<ConfigUiState>
        val cfg = state.value.config.copy(enabled = false, targetDeviceId = "fixture-id")
        val picked = AndroidBluetoothConnector.BondedDevice(address, label, "fixture-id")
        state.value = ConfigUiState(cfg, listOf(picked))
        advance(80)
        assertTrue(scans.isEmpty())
    }
    @After fun verifyIsolation() {
        assertNull(shadowOf(app).nextStartedService)
        assertFalse(Diagnostics.events.value.any { it == com.podswitch.core.Trace.REQUEST })
        host.close()
        recomposer.cancel()
        scope.cancel()
        assertTrue(scans.isEmpty())
    }
    @Test
    @Config(sdk = [35], qualifiers = "en-rUS")
    fun englishDiagnosticRunsWithoutSwitching() {
        read("Check BLE signal")
        click("Check BLE signal")
        assertEquals(1, scans.size)
        advance(7000)
        read("No new BLE signals in 7 seconds")
    }

    @Test fun offButtonAddressBeforeLimit() {
        click()
        val cb = requireNotNull(scans.single().scanCallback())
        advance(1799); send(cb, address)
        assertTrue(scans.isEmpty())
        read("주소 일치 · 첫 수신 1.799초 (1.8초 미만)")
    }
    @Test fun exactAdvertisedNameAtLimit() {
        click()
        val cb = requireNotNull(scans.single().scanCallback())
        advance(1800); send(cb, random, label)
        read("광고명 정확히 일치 · 첫 수신 1.800초 (1.8초 이상)")
    }
    @Test fun staleFutureAndNoFresh() {
        val old = SystemClock.elapsedRealtimeNanos() - 1
        click()
        val cb = requireNotNull(scans.single().scanCallback())
        send(cb, address, stamp=old); send(cb, address, stamp=Long.MAX_VALUE)
        advance(6999); assertEquals(1, scans.size)
        advance(1); assertTrue(scans.isEmpty())
        send(cb, address)
        read("7초간 새 BLE 신호 없음")
    }
    @Test fun onlyOtherFreshSignals() {
        click()
        val cb = requireNotNull(scans.single().scanCallback())
        send(cb, random, "fixture"); send(cb, random, "Fixture extra"); send(cb, random)
        advance(7000); read("새 신호 3건 · 주소와 광고명 모두 불일치")
    }
    @Test fun leavingCancelsAndIgnoresDelayedHit() {
        click()
        val cb = requireNotNull(scans.single().scanCallback())
        host.pause(); assertTrue(scans.isEmpty())
        host.stop(); send(cb, address); advance(7100)
        host.restart().start().resume().visible()
        read("검사를 취소했습니다")
    }
    @Test fun permissionDenied() {
        shadowOf(app).denyPermissions(Manifest.permission.BLUETOOTH_SCAN)
        click(); assertTrue(scans.isEmpty()); read("근처 기기 권한이 필요합니다")
    }
    @Test fun platformFailureIsDistinct() {
        click(); requireNotNull(scans.single().scanCallback()).onScanFailed(2)
        assertTrue(scans.isEmpty()); read("스캔 실패 · 오류 코드 2")
    }

    @Test fun screenOffCancelsBeforeAnyMatch() {
        click()
        val cb = requireNotNull(scans.single().scanCallback())
        val power = shadowOf(requireNotNull(app.getSystemService(android.os.PowerManager::class.java)))
        power.setIsInteractive(false)
        try {
            send(cb, address)
            assertTrue(scans.isEmpty())
        } finally { power.setIsInteractive(true) }
        read("검사를 취소했습니다")
    }
    @Test fun lateMatchDoesNotExtendAutomaticWindow() {
        click()
        val cb = requireNotNull(scans.single().scanCallback())
        advance(6500)
        send(cb, address, label)
        send(cb, random, label)
        assertTrue(scans.isEmpty())
        read("주소와 광고명 일치 · 첫 수신 6.500초 (1.8초 이상)")
    }

    private fun extendedPacket(addr: String) = ScanResult(
        adapter.getRemoteDevice(addr), 0, android.bluetooth.BluetoothDevice.PHY_LE_1M,
        android.bluetooth.BluetoothDevice.PHY_LE_2M, 1, ScanResult.TX_POWER_NOT_PRESENT,
        -80, 0, null, SystemClock.elapsedRealtimeNanos()
    )
    @Test fun extendedAddressMatchesEvenWithoutLocalName() {
        click()
        val scan = scans.single()
        val options = requireNotNull(scan.scanSettings())
        assertFalse(options.legacy)
        assertEquals(android.bluetooth.BluetoothDevice.PHY_LE_1M, options.phy)
        advance(250)
        val packet = extendedPacket(address)
        assertFalse(packet.isLegacy)
        requireNotNull(scan.scanCallback()).onScanResult(1, packet)
        assertTrue(scans.isEmpty())
        read("확장 광고 · 주소 일치 · 첫 수신 0.250초 (1.8초 미만)")
    }
    @Test fun unrelatedExtendedPacketsAreOnlyCounted() {
        click()
        val cb = requireNotNull(scans.single().scanCallback())
        cb.onScanResult(1, extendedPacket(random))
        send(cb, random)
        advance(7000)
        read("새 신호 2건 · 주소와 광고명 모두 불일치 (확장 광고 1건)")
    }
    @Test fun legacyStillWorks() {
        click()
        send(requireNotNull(scans.single().scanCallback()), address)
        read("기본 광고 · 주소 일치")
    }
}
