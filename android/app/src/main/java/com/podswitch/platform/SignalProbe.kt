package com.podswitch.platform

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import com.podswitch.R
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import com.podswitch.core.Candidate
import com.podswitch.core.Presence
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.State
import java.util.Locale

data class ProbeState(val message: String, val busy: Boolean = false)

/** Foreground observation only. No A2DP, service, preferences or diagnostic log dependency. */
class SignalProbe(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val status = mutableStateOf(ProbeState(context.getString(R.string.probe_ready)))
    val state: State<ProbeState> = status
    private var cancelCurrent: (() -> Unit)? = null

    fun cancel() { cancelCurrent?.invoke() }
    fun reset() {
        cancel()
        status.value = ProbeState(context.getString(R.string.probe_reset))
    }

    private fun interactive() = context.getSystemService(PowerManager::class.java)?.isInteractive == true
    private fun show(text: String) { status.value = ProbeState(text) }

    fun start(target: Candidate?) {
        if (cancelCurrent != null) return
        if (!BleScanner.allowed(context)) return show(context.getString(R.string.probe_denied))
        if (!interactive()) return show(context.getString(R.string.probe_cancel))
        if (target == null) return show(context.getString(R.string.probe_target))
        try {
            val radio = context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner
                ?: return show(context.getString(R.string.probe_off))
            val options = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                // Include extended advertising on the 1M primary PHY. The controller
                // follows the auxiliary advertising data on its secondary PHY.
                .setLegacy(false)
                .setPhy(BluetoothDevice.PHY_LE_1M)
                .setReportDelay(0L).build()
            var others = 0
            var extendedOthers = 0
            var done = false
            lateinit var callback: ScanCallback
            lateinit var timeout: Runnable
            fun finish(text: String) {
                if (done) return
                done = true
                cancelCurrent = null
                main.removeCallbacks(timeout)
                val outcome = try {
                    radio.stopScan(callback)
                    text
                } catch (_: SecurityException) { context.getString(R.string.probe_denied) }
                  catch (_: RuntimeException) { context.getString(R.string.probe_error) }
                show(outcome)
            }
            fun checkReady(): Boolean {
                if (done) return false
                if (!interactive()) finish(context.getString(R.string.probe_cancel))
                else if (!BleScanner.allowed(context)) finish(context.getString(R.string.probe_denied))
                return !done
            }
            fun noMatch() = if (others == 0) context.getString(R.string.probe_empty)
                else context.getString(R.string.probe_other, others, extendedOthers)
            timeout = Runnable { if (checkReady()) finish(noMatch()) }
            val start = SystemClock.elapsedRealtimeNanos()
            callback = object : ScanCallback() {
                override fun onScanFailed(errorCode: Int) {
                    if (checkReady()) finish(context.getString(R.string.probe_code, errorCode))
                }
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    if (!checkReady()) return
                    val now = SystemClock.elapsedRealtimeNanos()
                    if (now - start >= DURATION_MS * 1_000_000L) return finish(noMatch())
                    if (result.timestampNanos !in start..now) return
                    try {
                        // Read the advertisement itself, never the cached device name or RSSI.
                        val byAddress = target.address.equals(result.device.address, ignoreCase = true)
                        val byName = !target.name.isNullOrBlank() && result.scanRecord?.deviceName == target.name
                        val how = when {
                            byAddress && byName -> context.getString(R.string.probe_both)
                            byAddress -> context.getString(R.string.probe_address)
                            byName -> context.getString(R.string.probe_name)
                            else -> {
                                others++
                                if (!result.isLegacy) extendedOthers++
                                return
                            }
                        }
                        // Same exclusive delivery deadline as the automatic gate.
                        val elapsed = now - start
                        val early = elapsed < Presence.WINDOW_MS * 1_000_000L
                        val time = String.format(Locale.ROOT, "%.3f", (elapsed / 1_000_000L) / 1000.0)
                        val cutoff = if (early) context.getString(R.string.probe_early) else context.getString(R.string.probe_late)
                        val format = if (result.isLegacy) context.getString(R.string.probe_legacy) else context.getString(R.string.probe_extended)
                        finish(context.getString(R.string.probe_result, format, how, time, cutoff))
                    } catch (_: SecurityException) { finish(context.getString(R.string.probe_denied)) }
                      catch (_: RuntimeException) { finish(context.getString(R.string.probe_error)) }
                }
            }
            cancelCurrent = { finish(context.getString(R.string.probe_cancel)) }
            status.value = ProbeState(context.getString(R.string.probe_progress), true)
            main.postDelayed(timeout, DURATION_MS)
            // No hardware target filter here: distinguish silence from nonmatching fresh results.
            try { radio.startScan(null, options, callback) }
            catch (_: SecurityException) { finish(context.getString(R.string.probe_denied)) }
            catch (_: RuntimeException) { finish(context.getString(R.string.probe_error)) }
        } catch (_: SecurityException) { show(context.getString(R.string.probe_denied)) }
          catch (_: RuntimeException) { show(context.getString(R.string.probe_error)) }
    }

    private companion object {
        const val DURATION_MS = 7000L
    }
}
