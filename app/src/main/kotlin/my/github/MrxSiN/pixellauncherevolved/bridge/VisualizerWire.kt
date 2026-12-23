package my.github.MrxSiN.pixellauncherevolved.bridge

import android.os.IBinder

/**
 * What the launcher and SystemUI agree on for the music visualizer. While a Now playing card with a
 * visualizer is on screen the launcher makes a `SharedMemory` and broadcasts [Bridge.VISUALIZER]
 * with a binder; SystemUI calls [TAKE] on it for the memory, and writes the levels there as they come
 * for as long as [WANTED] says so. The reply to [TAKE] is the Int 1 and the memory, or 0 when the
 * card has gone in the meantime.
 *
 * Memory, bytes: [SEQUENCE] an Int that grows after each write; [WANTED] an Int the launcher sets to
 * 0 when it is done; [BANDS] levels from [BANDS_AT], low to high frequencies, 0 to 255.
 */
object VisualizerWire {
    const val TAKE = IBinder.FIRST_CALL_TRANSACTION
    const val SEQUENCE = 0
    const val WANTED = 4
    const val BANDS_AT = 8
    const val BANDS = 32
    const val SIZE = BANDS_AT + BANDS
}
