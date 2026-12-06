package my.github.MrxSiN.pixellauncherevolved.lock

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock

import java.lang.reflect.Method

import my.github.MrxSiN.pixellauncherevolved.core.Logger

/**
 * Ends the screen from inside SystemUI, which needs no help to do it.
 *
 * `PowerManager.goToSleep` needs `DEVICE_POWER`, which is why the launcher has
 * to go through this module's app and a root shell ([RootScreenLocker]).
 * SystemUI holds that permission itself, so a gesture SystemUI sees can end the
 * screen directly — no root, and no shell to wait for.
 *
 * It sleeps for `GO_TO_SLEEP_REASON_SLEEP_BUTTON`, the reason the home screen's
 * root sleep key ([RootScreenLocker]) carries, so both gestures end alike: the
 * keyguard locks at once, as it does for that key, and SystemUI keeps its lift
 * reveal rather than the power button's sweep into the button's edge. The
 * one-argument call sleeps for the application reason instead, which leaves the
 * phone unlocked until the screen lock delay has passed. The reason is read by
 * name, and a build without it falls back to that one-argument call.
 * The methods are hidden, and reached by reflection; SystemUI is a platform app,
 * which the hidden API restrictions do not apply to.
 */
class SystemUiScreenLocker(private val context: Context, private val logger: Logger) : ScreenLocker {

    /** `goToSleep(time, reason, flags)` with the sleep key's reason, or null on a build without either. */
    private val asSleepKey: Pair<Method, Int>? by lazy {
        runCatching {
            val reason = PowerManager::class.java.getField(SLEEP_BUTTON).getInt(null)
            val int = Int::class.javaPrimitiveType
            PowerManager::class.java.getMethod("goToSleep", Long::class.javaPrimitiveType, int, int) to reason
        }.onFailure { logger.warn("SystemUI ends the screen without locking it at once on this build", it) }.getOrNull()
    }

    private val goToSleep by lazy {
        runCatching { PowerManager::class.java.getMethod("goToSleep", Long::class.javaPrimitiveType) }
            .onFailure { logger.warn("SystemUI cannot end the screen on this build", it) }
            .getOrNull()
    }

    override fun lock(): Boolean {
        val power = context.getSystemService(PowerManager::class.java) ?: return false
        val now = SystemClock.uptimeMillis()
        val key = asSleepKey

        return runCatching {
            if (key != null) key.first.invoke(power, now, key.second, 0) else (goToSleep ?: return false).invoke(power, now)
        }.onFailure { logger.warn("The screen refused to end", it) }.isSuccess
    }

    private companion object {
        const val SLEEP_BUTTON = "GO_TO_SLEEP_REASON_SLEEP_BUTTON"
    }
}
