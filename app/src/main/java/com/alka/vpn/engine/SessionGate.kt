package com.alka.vpn.engine

import java.util.concurrent.TimeUnit

class SessionOwnership {
    @Volatile
    var owner: Int = 0
        private set

    fun claim(gen: Int) {
        owner = gen
    }

    fun owns(gen: Int): Boolean = gen != 0 && owner == gen

    fun release(gen: Int): Boolean {
        if (!owns(gen)) return false
        owner = 0
        return true
    }

    fun clear() {
        owner = 0
    }
}

object SessionPolicy {
    fun staleAttemptMayTeardown(owner: Int, attemptGen: Int): Boolean =
        attemptGen != 0 && owner == attemptGen

    fun nextSessionMayStart(
        disconnectFinished: Boolean,
        previousAttemptFinished: Boolean,
        forcedCleanupDone: Boolean
    ): Boolean = disconnectFinished && (previousAttemptFinished || forcedCleanupDone)
}

object NativeProcess {
    fun stop(process: Process?) {
        if (process == null) return
        runCatching { process.outputStream.close() }
        runCatching { process.destroy() }
        val exited = runCatching {
            process.waitFor(1_500, TimeUnit.MILLISECONDS)
        }.getOrDefault(false)
        if (!exited) {
            runCatching { process.destroyForcibly() }
            runCatching { process.waitFor(1_000, TimeUnit.MILLISECONDS) }
        }
    }
}
