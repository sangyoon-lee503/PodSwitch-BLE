package com.podswitch

import com.podswitch.core.*
import org.junit.Assert.*
import org.junit.Test

class PresenceTest : SettingsStore, NotificationPresenter, BluetoothConnector {
    private val scanner = FakeScanner()
    private var config = Config(true, Mode.STEAL, Category.entries.toSet(), "chosen")
    private val trace = mutableListOf<Trace>()
    private var playing = true
    private var paired = true
    private var active = false
    private var manual = 0
    private var ask = 0
    private val attempts = mutableListOf<String>()
    private var before: () -> Unit = {}
    private val controller = Coordinator(this, this, this, Presence(scanner) { trace.add(it) }) { playing }
    private fun start(category: Category = Category.MEDIA) =
        controller.handle(SwitchEvent.AudioStarted(category))
    private fun stop() = controller.handle(SwitchEvent.AudioStopped)
    override fun currentConfig() = config
    override fun isPaired(targetDeviceId: String) = paired
    override fun isActiveOutput(targetDeviceId: String) = active
    override fun connect(targetDeviceId: String) { manual++ }
    override fun connectOnce(targetDeviceId: String, valid: () -> Boolean): Boolean {
        before()
        if (valid()) attempts.add(targetDeviceId)
        return false // even a refused connection must not retry
    }
    override fun showAsk() { ask++ }
    override fun clearAsk() {}
    private fun none() { assertTrue(attempts.isEmpty()); assertEquals(0, manual) }

    @Test fun exactNameAloneNeverTriggersConnection() {
        start()
        scanner.emit(scanner.now, "random", "exact")
        scanner.emit(scanner.now, "random", "Exact extra")
        none()
        scanner.emit(scanner.now, "random", "Exact")
        scanner.emit(scanner.now, null, "Exact")
        none()
        scanner.emit(scanner.now, "PAIRED", null)
        assertEquals(listOf("chosen"), attempts)
        assertEquals(1, scanner.stops); assertEquals(1, scanner.clears)
    }
    @Test fun onceEvenAfterSystemRefusalAndDuplicateResults() {
        start(); start(); scanner.hit(); scanner.hit(); start(); scanner.timeout()
        assertEquals(1, scanner.scans); assertEquals(listOf("chosen"), attempts)
        assertEquals(0, manual)
    }
    @Test fun timeoutCannotReopenOnLateHitOrDuplicateStart() {
        start(); assertEquals(1800L, scanner.delay)
        scanner.timeout(); scanner.hit(); start(); none()
        assertEquals(1, scanner.scans); assertEquals(1, scanner.stops)
        assertEquals(1, scanner.clears); assertTrue(Trace.TIMEOUT in trace)
    }
    @Test fun staleFutureAndElapsedWindow() {
        start()
        scanner.emit(scanner.now - 1, "paired", null)
        scanner.emit(scanner.now + 1, "paired", null)
        scanner.now += 1_800_000_000L; scanner.hit()
        none(); assertEquals(2, trace.count { it == Trace.STALE })
        assertEquals(Trace.TIMEOUT, trace.last())
    }
    @Test fun permissionDeniedOrRevoked() {
        scanner.ok = false; start(); assertEquals(0, scanner.scans); stop()
        scanner.ok = true; start(); scanner.ok = false; scanner.hit(); none()
        assertEquals(2, trace.count { it == Trace.DENIED })
    }
    @Test fun scanErrorAndExceptionCancelTimers() {
        start(); scanner.fail(); scanner.hit(); stop()
        scanner.throwing = true; start(); none()
        assertTrue(Trace.ERROR in trace); assertTrue(Trace.DENIED in trace)
        assertEquals(2, scanner.clears)
    }
    @Test fun stopAndRestartSameCategoryIgnoresOldResults() {
        start(); val old = scanner.emit; val late = scanner.timeout
        stop(); start(); old(scanner.now, "paired", null); late(); none()
        assertEquals(1, scanner.stops); assertEquals(1, scanner.clears)
        scanner.hit(); assertEquals(1, attempts.size)
    }
    @Test fun replacementCancelsOldSession() {
        start(); val old = scanner.emit; start(Category.CALL); old(scanner.now, "paired", null)
        none(); assertEquals(1, scanner.stops); assertEquals(1, scanner.clears)
        scanner.hit(); assertEquals(1, attempts.size)
    }
    @Test fun serviceStopCancelsAll() {
        start(); controller.stop(); scanner.hit(); scanner.timeout(); start(); none()
        assertEquals(1, scanner.stops); assertEquals(1, scanner.clears); assertEquals(1, scanner.scans)
    }
    @Test fun finalGuardRejectsSettingsChanges() {
        val original = config
        for (changed in listOf(config.copy(enabled=false), config.copy(mode=Mode.ASK),
            config.copy(targetDeviceId="other"), config.copy(enabledCategories=emptySet()))) {
            config = original; start(); config = changed; scanner.hit(); stop(); none()
        }
    }
    @Test fun activeOrUnpairedOrStoppedAtCallback() {
        start(); paired = false; scanner.hit(); stop(); paired = true
        start(); active = true; scanner.hit(); stop(); active = false
        start(); playing = false; scanner.hit(); none()
    }
    @Test fun checkAgainAtInvocation() {
        before = { playing = false }; start(); scanner.hit(); none(); stop()
        playing = true; before = { scanner.now += 1_800_000_001L }; start(); scanner.hit(); none()
    }
    @Test fun askBypassesScan() {
        scanner.ok = false; config = config.copy(mode=Mode.ASK)
        start(); controller.handle(SwitchEvent.UserAcceptedSwitch)
        assertEquals(1, ask); assertEquals(1, manual); assertEquals(0, scanner.scans)
        assertTrue(attempts.isEmpty())
    }
    @Test fun manualCancelsPending() {
        start(); controller.handle(SwitchEvent.UserAcceptedSwitch); scanner.hit()
        assertEquals(1, manual); assertTrue(attempts.isEmpty())
    }

    @Test fun immediateSwitchRequiresExplicitOptOutAndNeverRetries() {
        assertTrue(config.checkPresence)
        config = config.copy(checkPresence = false)
        start(); start()
        assertEquals(listOf("chosen"), attempts)
        assertEquals(0, scanner.scans)
        assertEquals(0, manual)
    }

    @Test fun changingPreferenceDoesNotBypassAnOutstandingScan() {
        start()
        config = config.copy(checkPresence = false)
        scanner.hit()
        none()
        stop(); start()
        assertEquals(listOf("chosen"), attempts)
    }

    @Test fun immediateSwitchStillHonoursPermissionsAndAudioState() {
        config = config.copy(checkPresence = false)
        scanner.ok = false; start(); stop()
        scanner.ok = true; playing = false; start()
        none()
    }
}
