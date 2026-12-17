package com.podswitch.platform

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.*
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.podswitch.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/** Only the opaque HMAC is stored in preferences. The key stays in this app's keystore. */
internal object TargetToken {
    private const val alias = "paired-target-v1"
    private const val algorithm = KeyProperties.KEY_ALGORITHM_HMAC_SHA256
    private val key by lazy {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey) ?: KeyGenerator.getInstance(algorithm, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN).build())
            generateKey()
        }
    }
    fun of(address: String): String {
        val bytes = Mac.getInstance(algorithm).run { init(key); doFinal(address.toByteArray()) }
        return android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
    }
}

object Diagnostics {
    val events = MutableStateFlow<List<Trace>>(emptyList())
    fun record(code: Trace) {
        events.value = (listOf(code) + events.value).take(6)
    }
}

class BleScanner(private val context: Context, private val connector: AndroidBluetoothConnector) : Scanner {
    private val main = Handler(Looper.getMainLooper())
    companion object {
        fun allowed(context: Context) = listOf(Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT).all {
                context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
            }
    }
    override fun permitted() = allowed(context)
    override fun nowNs() = SystemClock.elapsedRealtimeNanos()
    override fun target(id: String) = runCatching {
        connector.findBondedDevice(id)?.let { Candidate(it.address, null) }
    }.getOrNull()
    override fun timer(delayMs: Long, fire: () -> Unit): Cancel {
        val job = Runnable { fire() }
        main.postDelayed(job, delayMs)
        return Cancel { main.removeCallbacks(job) }
    }
    override fun scan(target: Candidate, result: (Long, String?, String?) -> Unit, failure: () -> Unit): Cancel {
        val scanner = checkNotNull(context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner)
        val filters = listOf(ScanFilter.Builder().setDeviceAddress(target.address).build())
        val options = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setLegacy(false)
            .setPhy(BluetoothDevice.PHY_LE_1M)
            .setReportDelay(0).build()
        val callback = object : ScanCallback() {
            override fun onScanResult(type: Int, r: ScanResult) {
                val stamp = r.timestampNanos
                val address = runCatching { r.device.address }.getOrNull()
                main.post { result(stamp, address, null) }
            }
            override fun onScanFailed(errorCode: Int) { main.post { failure() } }
        }
        val cancel = Cancel {
            runCatching { scanner.stopScan(callback) }.onFailure { Diagnostics.record(Trace.ERROR) }
        }
        try { scanner.startScan(filters, options, callback) }
        catch (e: RuntimeException) { cancel.cancel(); throw e }
        return cancel
    }
}
