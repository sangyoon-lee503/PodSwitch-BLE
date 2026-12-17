package com.podswitch.core

/** Called only on the main looper. One automatic opportunity per uninterrupted category. */
class Coordinator(
    private val settings: SettingsStore,
    private val connector: BluetoothConnector,
    private val notifier: NotificationPresenter,
    private val presence: Presence,
    private val playing: (Category) -> Boolean,
) {
    private var notificationPending = false
    private var current: Category? = null
    private var generation = 0L
    private var stopped = false

    private fun invalidate() {
        generation++
        presence.cancel()
        current = null
    }
    private fun clearPrompt() {
        if (notificationPending) notifier.clearAsk()
        notificationPending = false
    }
    fun stop() {
        stopped = true
        invalidate()
        clearPrompt()
    }

    fun handle(event: SwitchEvent) {
        if (stopped) return
        if (event == SwitchEvent.AudioStopped) {
            invalidate()
            clearPrompt()
            return
        }
        val config = settings.currentConfig()
        if (event is SwitchEvent.AudioStarted) {
            if (current == event.category && config.mode == Mode.STEAL) {
                presence.log(Trace.DUPLICATE)
                return
            }
            invalidate()
            current = event.category
        } else {
            generation++
            presence.cancel()
        }
        val id = config.targetDeviceId ?: return
        if (event is SwitchEvent.AudioStarted && config.mode == Mode.STEAL && !presence.allowed()) return
        val status = DeviceStatus(connector.isPaired(id), connector.isActiveOutput(id), notificationPending)
        when (SwitchEngine.decide(event, config, status)) {
            SwitchAction.None -> Unit
            SwitchAction.Notify -> {
                notificationPending = true
                notifier.showAsk()
                presence.log(Trace.ASK)
            }
            SwitchAction.Connect -> {
                clearPrompt()
                if (event !is SwitchEvent.AudioStarted) {
                    connector.connect(id)
                    return
                }
                val session = generation
                fun attempt(timely: () -> Boolean) {
                    fun valid() = !stopped && generation == session && current == event.category &&
                        settings.currentConfig() == config && playing(event.category) && timely()
                    if (!valid() || !connector.isPaired(id) || connector.isActiveOutput(id)) {
                        presence.log(Trace.INVALID)
                    } else {
                        val accepted = connector.connectOnce(id, ::valid)
                        presence.log(if (accepted) Trace.ACCEPTED else Trace.SKIP)
                    }
                }
                if (config.checkPresence) {
                    presence.check(id, ::attempt)
                } else {
                    // Explicit preference only. Never fall back to an unverified connection on timeout.
                    presence.log(Trace.DIRECT)
                    attempt { presence.allowed() }
                }
            }
        }
    }
}
