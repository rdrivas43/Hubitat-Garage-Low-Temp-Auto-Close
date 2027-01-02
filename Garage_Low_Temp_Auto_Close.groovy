/**
 *  Garage Low-Temp Auto-Close
 *
 *  Version: 2.1.0  (2027-01-01)
 *
 *  Purpose:
 *    Closes any open garage door after it has stayed open for a set number of
 *    minutes while the garage temperature is below a threshold.  Replaces the
 *    Rule Machine rule "Close Garage Doors - Low Temp".
 *
 *  Behavior:
 *    - Re-evaluates whenever a door changes state, the temperature reports,
 *      or the override switch changes, plus once an hour as a safety net.
 *    - Each door has its own countdown.  It starts when that door is open, the
 *      garage is cold and the override is off.  Opening a second door does not
 *      inherit the first door's elapsed time.
 *    - Countdowns are stored as start times, so repeated temperature reports
 *      do NOT restart them, and a lost timer is rebuilt by the next event.
 *    - A door's countdown is cancelled when that door closes.  All countdowns
 *      are cancelled when the override turns on or the garage warms up.  Once
 *      a countdown is running, "warms up" means 1 degree above the threshold,
 *      so a reading hovering at the threshold does not keep resetting it.
 *    - A warning (notification and/or switch) is given before closing.  New
 *      installs start with 10 seconds.
 *    - If the temperature sensor goes silent, its last reading can't be trusted,
 *      so auto-close pauses and a notification is sent if a door is open.
 *    - With a motion sensor chosen, a door is not closed until there has been no
 *      motion for a few minutes.
 *    - Close commands are sent one door at a time, a few seconds apart, so the
 *      Tailwind controllers are not flooded (this caused 408 timeouts).
 *    - After the doors have had time to close, the app verifies them.  Doors
 *      still open get one retry.  A door that closed and was then reopened by
 *      someone is NOT retried; it gets a fresh countdown instead.
 *    - If a door still is not closed, a failure notification is sent and the app
 *      leaves that door alone until it reports closed, the override switch is
 *      turned on, the app settings are saved, or the hub restarts.  A reminder
 *      is sent every hour (adjustable) while it stays open in the cold.
 *
 *  Install:
 *    Developer Tools > Apps Code > New App, paste, Save.
 *    Apps > Add User App > Garage Low-Temp Auto-Close.
 *
 *  Upgrade from the earlier version:
 *    Replace the code and Save, then open the installed app and click Done.
 *    Done is required: it creates the new subscriptions and hourly check.
 *
 *  Safety note:
 *    This app closes doors unattended.  It relies on the opener's own safety
 *    sensors for obstruction protection.  Use the override switch while
 *    working in the garage.
 *
 *  Version history:
 *    2.1.0  2027-01-01  Auto-close pauses when the temperature sensor is silent,
 *                       instead of acting on an old reading.  Reminders while a
 *                       door that failed to close stays open.  Optional motion
 *                       sensors delay closing.  New installs warn for 10 seconds
 *                       before closing and start with debug logging off.
 *                       Settings page points out a missing warning or
 *                       notification device.
 *    2.0.1  2026-12-27  Namespace changed from 43C to rdrcode.  Added importUrl.
 *                       No change to how doors are monitored or closed.
 *    2.0.0  2026-12-21  Separate countdown per door.  Reopened doors are not
 *                       treated as failed closes.  Doors that fail to close are
 *                       left alone after one retry.  Added warning before
 *                       closing, silent sensor alert, hub restart handling,
 *                       hourly check, 1 degree buffer and version display.
 *    1.0.0              Original version.
 *
 *  When releasing a new version, update appVersion() and appVersionDate() below,
 *  the Version line at the top, and this history.
 */

String appVersion() { return "2.1.0" }
String appVersionDate() { return "2027-01-01" }

definition(
    name: "Garage Low-Temp Auto-Close",
    namespace: "rdrcode",
    author: "Robert",
    description: "Closes open garage doors after a delay when the garage is cold.",
    category: "Convenience",
    singleInstance: false,
    singleThreaded: true,   // Run one event at a time so state is never overwritten by an overlapping run.
    iconUrl: "",
    iconX2Url: "",
    importUrl: "https://raw.githubusercontent.com/rdrivas43/Hubitat-Garage-Low-Temp-Auto-Close/main/Garage_Low_Temp_Auto_Close.groovy"
)

preferences {
    page(name: "mainPage")
}

def mainPage() {
    dynamicPage(name: "mainPage", title: "Garage Low-Temp Auto-Close", install: true, uninstall: true) {
        section("Devices") {
            input "doors", "capability.garageDoorControl", title: "Garage doors to monitor and close", multiple: true, required: true
            input "tempSensor", "capability.temperatureMeasurement", title: "Garage temperature sensor (averaged sensor recommended, e.g. Garage-Temp)", multiple: false, required: true
            input "pauseHours", "number", title: "Pause auto-close if the temperature sensor has been silent for this many hours (0 = never pause)", defaultValue: 6, range: "0..168", required: false
        }
        section("Settings") {
            input "threshold", "decimal", title: "Close doors when temperature is below (°F)", defaultValue: 57, required: true
            input "delayMinutes", "number", title: "Minutes a door must stay open while cold before closing", defaultValue: 10, range: "0..240", required: true
        }
        section("Close and verify") {
            input "spacingSeconds", "number", title: "Seconds between close commands to different doors", defaultValue: 5, range: "1..60", required: true
            input "verifySeconds", "number", title: "Seconds to wait before checking that doors closed", defaultValue: 90, range: "30..600", required: true
            input "retryEnable", "bool", title: "Retry once if a door is still open", defaultValue: true
        }
        section("Motion (optional)") {
            input "motionSensors", "capability.motionSensor", title: "Don't close while these sensors see motion", multiple: true, required: false, submitOnChange: true
            if (motionSensors) {
                input "motionMinutes", "number", title: "Minutes without motion before a door may close", defaultValue: 5, range: "1..120", required: false
            }
        }
        section("Warning before closing") {
            if (setting(warnSeconds, 10) < 5) {
                paragraph "<span style='color:#e0483a'><b>Check:</b> there is little or no warning before a door closes. Use at least 5 seconds, unless your door controller gives its own light and sound warning.</span>"
            }
            input "warnSeconds", "number", title: "Seconds of warning before a door closes (0 = no warning)", defaultValue: 10, range: "0..600", required: false, submitOnChange: true
            input "warnSwitch", "capability.switch", title: "Light or siren switch to turn on during the warning and while doors close", multiple: false, required: false
        }
        section("Optional") {
            if (!notifyDevices) {
                paragraph "<span style='color:#e0483a'><b>Check:</b> no notification device is chosen, so you won't be told if a door fails to close.</span>"
            }
            input "overrideSwitch", "capability.switch", title: "Override switch (when ON, auto-close is disabled)", multiple: false, required: false
            input "notifyDevices", "capability.notification", title: "Send notification to", multiple: true, required: false, submitOnChange: true
            input "notifyOnClose", "bool", title: "Also notify when doors are being closed (failures are always notified)", defaultValue: true
            input "remindMinutes", "number", title: "Remind every this many minutes while a door that failed to close is still open in the cold (0 = off)", defaultValue: 60, range: "0..1440", required: false
            input "staleHours", "number", title: "Notify if the temperature sensor has been silent for this many hours (0 = off)", defaultValue: 24, range: "0..168", required: false
            input "logEnable", "bool", title: "Enable debug logging (turns off automatically after 30 minutes)", defaultValue: false
        }
        section("Name") {
            label title: "App name", required: false
        }
        section("Version") {
            paragraph "Version ${appVersion()} (${appVersionDate()})"
        }
    }
}

// ---------------------------------------------------------------------------
//  Lifecycle
// ---------------------------------------------------------------------------

def installed() {
    initialize()
}

def updated() {
    unsubscribe()
    unschedule()
    initialize()
}

def uninstalled() {
    warnSwitchOff()
}

def initialize() {
    log.info "${app.label ?: app.name} version ${appVersion()} starting."
    resetState()

    subscribe(doors, "door", eventHandler)
    subscribe(tempSensor, "temperature", eventHandler)
    if (overrideSwitch) {
        subscribe(overrideSwitch, "switch", eventHandler)
    }
    if (motionSensors) {
        subscribe(motionSensors, "motion", eventHandler)
    }
    subscribe(location, "systemStart", hubRestarted)

    runEvery1Hour("hourlyCheck")
    if (logEnable) {
        runIn(1800, "logsOff")
    }

    // Evaluate immediately so a door already open on a cold day is handled
    // without waiting for the next device event.
    evaluate()
}

/**
 *  Timers may be lost across a restart and doors may have moved while the hub
 *  was down, so start clean once devices have had a minute to report.
 */
def hubRestarted(evt) {
    log.info "Hub restarted.  Resetting countdowns."
    ["closeIfStillNeeded", "warnBeforeClose", "closeNext", "verifyClosed", "remindFailed"].each { unschedule(it) }
    resetState()
    runIn(60, "evaluate")
}

private void resetState() {
    warnSwitchOff()
    state.remove("pending")     // Used by the earlier version only.
    state.openSince = [:]       // door id -> time its countdown started (ms)
    state.warnedAt = [:]        // door id -> time its warning was given (ms)
    state.blocked = []          // door ids that failed to close and are left alone
    state.closing = false
    state.closingAt = 0
    state.closeQueue = []
    state.targetIds = []
    state.attempt = 0
    state.sensorAlerted = false
    state.pauseAlerted = false
}

// ---------------------------------------------------------------------------
//  Events and countdowns
// ---------------------------------------------------------------------------

def eventHandler(evt) {
    logDebug "Event: ${evt.displayName} ${evt.name} = ${evt.value}"

    if (evt.name == "door" && evt.value != "open") {
        String id = evt.deviceId.toString()
        // Use the event itself, not just the door's current value, so a quick
        // close-and-reopen still restarts that door's countdown.
        clearCountdown(id)
        if (evt.value == "closed") {
            state.blocked = ((state.blocked ?: []) as List).findAll { it != id }
            // The door did close.  If it opens again during this sequence, a
            // person opened it, so it must not be treated as a failed close.
            state.targetIds = ((state.targetIds ?: []) as List).findAll { it != id }
        }
    }
    if (evt.name == "motion" && evt.value == "active") {
        state.warnedAt = [:]    // Closing is put off, so warn again before it happens.
    }
    evaluate()
}

/**
 *  Updates the per-door countdowns and schedules the next warning and close.
 *  Scheduling is always recalculated from the stored start times, so calling
 *  this often is harmless.
 */
def evaluate() {
    updateCountdowns()

    if (state.closing) {
        if (!sequenceStalled()) {
            logDebug "Close sequence in progress.  Scheduling paused."
            return
        }
        log.warn "Close sequence stalled.  Resetting it."
        unschedule("closeNext")
        unschedule("verifyClosed")
        clearSequence()
    }

    Map since = (state.openSince ?: [:]) as Map
    if (!since) {
        unschedule("closeIfStillNeeded")
        unschedule("warnBeforeClose")
        warnSwitchOff()
        return
    }

    Map warned = (state.warnedAt ?: [:]) as Map
    if (!warned) {
        warnSwitchOff()
    }

    List unwarned = since.keySet().findAll { !warned.containsKey(it) } as List
    if (warnMs() > 0 && unwarned) {
        runIn(secondsUntil(unwarned.collect { warnTime(it) }.min()), "warnBeforeClose")
    } else {
        unschedule("warnBeforeClose")
    }

    Integer wait = secondsUntil(since.keySet().collect { closeTime(it) }.min())
    logDebug "${since.size()} door(s) counting down.  Next close in ${wait} s unless conditions clear."
    runIn(wait, "closeIfStillNeeded")
}

/**
 *  Starts a countdown for each door that is newly open, and drops countdowns
 *  that no longer apply.  Doors in "opening", "closing" or "unknown" states are
 *  not treated as open, so the app never commands a door that is mid-travel.
 */
private void updateCountdowns() {
    if (overridden()) {
        state.blocked = []
        state.openSince = [:]
        state.warnedAt = [:]
        return
    }
    checkPause()
    if (!isCold()) {
        state.openSince = [:]
        state.warnedAt = [:]
        return
    }

    Map oldSince = (state.openSince ?: [:]) as Map
    Map oldWarned = (state.warnedAt ?: [:]) as Map
    List blocked = (state.blocked ?: []) as List
    Map since = [:]
    Map warned = [:]

    doors.each { door ->
        String id = door.id.toString()
        String position = door.currentValue("door")
        if (position == "closed") {
            blocked = blocked.findAll { it != id }
        } else if (position == "open" && !blocked.contains(id)) {
            since[id] = oldSince[id] ?: now()
            if (oldWarned[id]) {
                warned[id] = oldWarned[id]
            }
        }
    }
    state.blocked = blocked
    state.openSince = since
    state.warnedAt = warned
}

def warnBeforeClose() {
    if (state.closing) {
        return      // evaluate() reschedules this when the sequence finishes.
    }
    updateCountdowns()

    Map since = (state.openSince ?: [:]) as Map
    Map warned = [:] + ((state.warnedAt ?: [:]) as Map)
    List ids = since.keySet().findAll { !warned.containsKey(it) && isDue(warnTime(it)) } as List

    if (ids) {
        ids.each { warned[it] = now() }
        state.warnedAt = warned
        Long seconds = warnMs().intdiv(1000)
        log.info "Warning: ${doorNames(ids)} will close in ${seconds} s."
        warnSwitchOn()
        notifyAll("Garage is ${temperatureText()}.  ${doorNames(ids)} will close in ${seconds} seconds.")
    }
    evaluate()
}

// ---------------------------------------------------------------------------
//  Close sequence
// ---------------------------------------------------------------------------

def closeIfStillNeeded() {
    if (state.closing) {
        return      // evaluate() reschedules this when the sequence finishes.
    }

    // Re-check at the moment of action.  Conditions may have changed in ways
    // that did not generate an event (for example, a missed device report).
    updateCountdowns()
    List ids = ((state.openSince ?: [:]) as Map).keySet().findAll { isDue(closeTime(it)) } as List
    if (!ids) {
        logDebug "Countdown ended but no door is due.  No action taken."
        evaluate()
        return
    }

    state.closing = true
    state.targetIds = ids
    ids.each { clearCountdown(it) }

    log.info "Closing ${doorNames(ids)}.  Garage temperature is ${temperatureText()}."
    warnSwitchOn()
    if (notifyOnClose != false) {
        notifyAll("Garage is ${temperatureText()}.  Closing: ${doorNames(ids)}.")
    }
    startCloseSequence(ids, 1)
}

/**
 *  Queues the given doors and sends close commands one at a time.
 */
private void startCloseSequence(List ids, Integer attempt) {
    state.closeQueue = ids
    state.attempt = attempt
    closeNext()
}

def closeNext() {
    state.closingAt = now()
    if (overridden()) {
        log.info "Override switch turned on.  Stopping close sequence."
        unschedule("verifyClosed")
        finishSequence()
        return
    }

    List queue = [] + ((state.closeQueue ?: []) as List)
    if (queue) {
        String id = queue.remove(0)
        state.closeQueue = queue

        def door = findDoor(id)
        // Skip a door that closed (and may have been reopened) while queued.
        Boolean stillTarget = ((state.targetIds ?: []) as List).contains(id)
        if (door && stillTarget && door.currentValue("door") == "open") {
            logDebug "Sending close to ${door.displayName}."
            try {
                door.close()
            } catch (e) {
                log.warn "Close command to ${door.displayName} failed: ${e.message}"
            }
        }
    }

    if (queue) {
        runIn(setting(spacingSeconds, 5), "closeNext")
    } else {
        Integer wait = setting(verifySeconds, 90)
        logDebug "All close commands sent (attempt ${state.attempt}).  Verifying in ${wait} s."
        runIn(wait, "verifyClosed")
    }
}

/**
 *  Checks the doors this sequence tried to close.  Retries open doors once,
 *  then notifies and leaves the door alone if it still is not closed.
 */
def verifyClosed() {
    if (overridden()) {
        log.info "Override switch is on.  Skipping door check."
        finishSequence()
        return
    }

    List ids = (state.targetIds ?: []) as List
    def notClosed = ids.collect { findDoor(it) }.findAll { it && it.currentValue("door") != "closed" }

    if (!notClosed) {
        log.info "Verified: all doors closed (attempt ${state.attempt})."
        finishSequence()
        return
    }

    def retryable = notClosed.findAll { it.currentValue("door") == "open" }
    if (retryEnable != false && (state.attempt ?: 1) < 2 && retryable) {
        log.warn "Still open after attempt ${state.attempt}: ${retryable*.displayName.join(', ')}.  Retrying."
        state.targetIds = notClosed.collect { it.id.toString() }
        startCloseSequence(retryable.collect { it.id.toString() }, 2)
        return
    }

    List failedIds = notClosed.collect { it.id.toString() }
    state.blocked = (((state.blocked ?: []) as List) + failedIds).unique()

    String detail = notClosed.collect { "${it.displayName} (${it.currentValue('door')})" }.join(", ")
    log.warn "Auto-close FAILED.  Not closed: ${detail}.  Leaving alone until closed or override is toggled."
    notifyAll("Garage door failed to close: ${detail}.  Garage is ${temperatureText()}.  Auto-close will not try again until the door has been closed" +
        (overrideSwitch ? " or the override is toggled." : "."))
    scheduleReminder()
    finishSequence()
}

private void scheduleReminder() {
    Integer minutes = setting(remindMinutes, 60)
    if (minutes > 0) {
        runIn(minutes * 60, "remindFailed")
    }
}

/** Repeats the failure notification until the door closes or the override is used. */
def remindFailed() {
    List open = ((state.blocked ?: []) as List).collect { findDoor(it) }.findAll { it && it.currentValue("door") != "closed" }
    if (!open || overridden()) {
        return
    }
    // A silent sensor can't show that the garage warmed up, so keep reminding.
    if (isCold() || sensorSilentFor(setting(pauseHours, 6))) {
        String detail = open.collect { "${it.displayName} (${it.currentValue('door')})" }.join(", ")
        log.warn "Reminder: still not closed: ${detail}."
        notifyAll("Reminder: garage door still not closed: ${detail}.  Garage is ${temperatureText()}.")
    }
    scheduleReminder()
}

private void clearSequence() {
    state.closing = false
    state.closeQueue = []
    state.targetIds = []
}

private void finishSequence() {
    clearSequence()
    // Pick up doors that became due, or were reopened, during the sequence.
    evaluate()
}

/** True when no step of the running sequence has happened for far too long. */
private Boolean sequenceStalled() {
    Long longestStep = Math.max(setting(spacingSeconds, 5), setting(verifySeconds, 90)) * 1000L
    return now() - ((state.closingAt ?: 0) as Long) > longestStep + 300000L
}

// ---------------------------------------------------------------------------
//  Hourly safety net
// ---------------------------------------------------------------------------

def hourlyCheck() {
    checkSensor()
    evaluate()
}

/** Sends one alert when the sensor goes silent, and re-arms when it returns. */
private void checkSensor() {
    Integer hours = setting(staleHours, 24)
    if (hours <= 0) {
        return
    }
    Boolean noValue = tempSensor.currentValue("temperature") == null
    Boolean silent = sensorSilentFor(hours)

    if (noValue || silent) {
        if (!state.sensorAlerted) {
            state.sensorAlerted = true
            String reason = noValue ? "has no temperature reading" : "has not reported in over ${hours} hours"
            log.warn "${tempSensor.displayName} ${reason}."
            notifyAll("${tempSensor.displayName} ${reason}.  Garage auto-close may not work correctly.")
        }
    } else {
        state.sensorAlerted = false
    }
}

/** True when the sensor has sent nothing for this many hours (0 = never silent). */
private Boolean sensorSilentFor(Integer hours) {
    if (hours <= 0) {
        return false
    }
    def last = tempSensor.getLastActivity() ?: tempSensor.currentState("temperature")?.date
    return last ? (now() - last.getTime() > hours * 3600000L) : false
}

/** Says once that auto-close is paused, when a silent sensor leaves an open door unattended. */
private void checkPause() {
    Integer hours = setting(pauseHours, 6)
    if (!sensorSilentFor(hours)) {
        state.pauseAlerted = false
        return
    }
    List open = doors.findAll { it.currentValue("door") == "open" }
    if (open && !state.pauseAlerted) {
        state.pauseAlerted = true
        log.warn "${tempSensor.displayName} has been silent for over ${hours} hours.  Auto-close is paused."
        notifyAll("Garage auto-close is paused: ${tempSensor.displayName} has not reported in over ${hours} hours.  Open now: ${open*.displayName.join(', ')}.")
    }
}

// ---------------------------------------------------------------------------
//  Helpers
// ---------------------------------------------------------------------------

private Boolean overridden() {
    return overrideSwitch ? (overrideSwitch.currentValue("switch") == "on") : false
}

/**
 *  True when temperature is known and below the threshold.  While a countdown
 *  is running, the limit is 1 degree higher (see Behavior above).
 */
private Boolean isCold() {
    def value = tempSensor.currentValue("temperature")
    if (value == null) {
        logDebug "Temperature unavailable.  Treating garage as not cold."
        return false
    }
    if (sensorSilentFor(setting(pauseHours, 6))) {
        logDebug "Temperature reading is too old.  Treating garage as not cold."
        return false
    }
    BigDecimal limit = (threshold != null ? threshold : 57) as BigDecimal
    if (state.openSince) {
        limit = limit + 1
    }
    return (value as BigDecimal) < limit
}

/** Setting value, or the default if it was never saved.  Zero is respected. */
private Integer setting(value, Integer fallback) {
    return value != null ? (value as Integer) : fallback
}

private Long warnMs() {
    return setting(warnSeconds, 10) * 1000L
}

/** When the door's open time is up and there is no recent motion, ignoring any warning. */
private Long delayEnds(String id) {
    return Math.max((state.openSince[id] as Long) + setting(delayMinutes, 10) * 60000L, motionClearsAt())
}

/** When the garage counts as empty.  A sensor stuck on "active" for 4 hours is ignored. */
private Long motionClearsAt() {
    Long quiet = setting(motionMinutes, 5) * 60000L
    Long latest = 0L
    motionSensors?.each { sensor ->
        def current = sensor.currentState("motion")
        if (current?.date) {
            Long changed = current.date.getTime()
            Boolean active = current.value == "active"
            if (active && now() - changed < 4 * 3600000L) {
                latest = Math.max(latest, now() + quiet)
            } else if (!active) {
                latest = Math.max(latest, changed + quiet)
            }
        }
    }
    return latest
}

private Long warnTime(String id) {
    return delayEnds(id) - warnMs()
}

/** When the door may close.  A configured warning always gets its full time. */
private Long closeTime(String id) {
    if (warnMs() <= 0) {
        return delayEnds(id)
    }
    Long warnedAt = (state.warnedAt?.get(id) ?: Math.max(now(), warnTime(id))) as Long
    return Math.max(delayEnds(id), warnedAt + warnMs())
}

/** Timers can fire slightly early, so allow a little slack. */
private Boolean isDue(Long time) {
    return time <= now() + 1500L
}

private Integer secondsUntil(Long time) {
    return Math.max(1L, (time - now() + 999L).intdiv(1000)) as Integer
}

private void clearCountdown(String id) {
    state.openSince = ((state.openSince ?: [:]) as Map).findAll { it.key != id }
    state.warnedAt = ((state.warnedAt ?: [:]) as Map).findAll { it.key != id }
}

private findDoor(id) {
    return doors.find { it.id.toString() == id.toString() }
}

private String doorNames(List ids) {
    return ids.collect { findDoor(it)?.displayName }.findAll { it }.join(", ")
}

private String temperatureText() {
    return "${tempSensor.currentValue('temperature')}°F"
}

/** A notification problem must never stop a door from being closed. */
private void notifyAll(String msg) {
    notifyDevices?.each { device ->
        try {
            device.deviceNotification(msg)
        } catch (e) {
            log.warn "Notification to ${device.displayName} failed: ${e.message}"
        }
    }
}

/** Only turns the switch on if it was off, so it is only turned off if we turned it on. */
private void warnSwitchOn() {
    if (warnSwitch && !state.warnSwitchOn && warnSwitch.currentValue("switch") != "on") {
        state.warnSwitchOn = true
        try {
            warnSwitch.on()
        } catch (e) {
            log.warn "Warning switch failed to turn on: ${e.message}"
        }
    }
}

private void warnSwitchOff() {
    if (state.warnSwitchOn) {
        state.warnSwitchOn = false
        try {
            warnSwitch?.off()
        } catch (e) {
            log.warn "Warning switch failed to turn off: ${e.message}"
        }
    }
}

def logsOff() {
    log.info "Debug logging disabled."
    app.updateSetting("logEnable", [value: "false", type: "bool"])
}

private void logDebug(String msg) {
    if (logEnable) {
        log.debug msg
    }
}
