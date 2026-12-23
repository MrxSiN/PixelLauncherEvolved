package my.github.MrxSiN.pixellauncherevolved.feature.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Display

import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executor
import java.util.concurrent.Executors

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

import my.github.MrxSiN.pixellauncherevolved.core.AndroidLogger
import my.github.MrxSiN.pixellauncherevolved.feature.focus.HardwarePicture
import my.github.MrxSiN.pixellauncherevolved.wallpaper.WallpaperPlan
import my.github.MrxSiN.pixellauncherevolved.wallpaper.WallpaperSpec

/**
 * The picture files: copied once from what was picked, read back at the size
 * they are shown. Everything that decodes or writes runs on [worker].
 */
internal object PageWallpaperPictures {

    /** A small ready-made copy for page previews, and its average colour to tint a page with. */
    class Thumb(val bitmap: Bitmap, val tint: Int)

    val worker: Executor by lazy {
        Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "ple-wallpapers").apply { isDaemon = true } }
    }

    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** Main thread. Kept small: the oldest look is dropped first. */
    private val thumbs = object : LinkedHashMap<String, Thumb>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Thumb>) = size > MAX_THUMBS
    }
    private val waiting = HashMap<String, MutableList<() -> Unit>>()

    /** Pictures that could not be drawn, so a preview asking again does not decode them for ever. */
    private val unreadable = HashSet<String>()

    fun directory(context: Context): File = File(context.createDeviceProtectedStorageContext().filesDir, DIRECTORY)

    fun displaySize(context: Context): Pair<Int, Int> {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)?.getRealMetrics(metrics)
        return metrics.widthPixels.coerceAtLeast(1) to metrics.heightPixels.coerceAtLeast(1)
    }

    /**
     * Copies the picked picture into the launcher's own folder, upright and no
     * larger than one and a half screens, and picks its starting dim. Worker
     * thread; throws for a file that is not a readable picture.
     */
    fun import(context: Context, uri: Uri, lightText: Boolean): WallpaperSpec {
        val (width, height) = displaySize(context)
        val longest = (max(width, height) * LONGEST_SIDE_SCREENS).roundToInt()
        // ImageDecoder turns the picture upright by its EXIF orientation.
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val side = max(info.size.width, info.size.height)
            if (side > longest) {
                decoder.setTargetSize(
                    (info.size.width.toLong() * longest / side).toInt().coerceAtLeast(1),
                    (info.size.height.toLong() * longest / side).toInt().coerceAtLeast(1),
                )
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val bytes = ByteArrayOutputStream().also { check(bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it)) }.toByteArray()
        val dim = WallpaperPlan.startingDim(behindIcons(bitmap, width, height), lightText)
        bitmap.recycle()

        val name = MessageDigest.getInstance("SHA-256").digest(bytes).take(16).joinToString("") { "%02x".format(it) } + ".jpg"
        val folder = directory(context)
        check(folder.isDirectory || folder.mkdirs()) { "no picture folder" }
        val file = File(folder, name)
        if (!file.isFile) {
            val partial = File(folder, "$name.part")
            partial.writeBytes(bytes)
            check(partial.renameTo(file)) { "the picture could not be kept" }
        }
        return WallpaperSpec(name, dim = dim)
    }

    /** The mean luminance of the part of the picture a screen shows its icons over. */
    private fun behindIcons(picture: Bitmap, width: Int, height: Int): Float {
        val crop = WallpaperPlan.crop(picture.width, picture.height, width, height, 50, 50, 100)
        var sum = 0f
        for (row in 0 until SAMPLES) {
            val y = crop[1] + (crop[3] - crop[1]) * (EDGE + (1f - 2 * EDGE) * (row + 0.5f) / SAMPLES)
            for (column in 0 until SAMPLES) {
                val x = crop[0] + (crop[2] - crop[0]) * (column + 0.5f) / SAMPLES
                sum += WallpaperPlan.luminance(
                    picture.getPixel(x.toInt().coerceIn(0, picture.width - 1), y.toInt().coerceIn(0, picture.height - 1)),
                )
            }
        }
        return sum / (SAMPLES * SAMPLES)
    }

    /** The stored file at no more than [longest] on its long side. Worker thread. */
    fun decode(context: Context, file: String, longest: Int): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(directory(context), file))) { decoder, info, _ ->
            val side = max(info.size.width, info.size.height)
            if (side > longest) {
                decoder.setTargetSize(
                    (info.size.width.toLong() * longest / side).toInt().coerceAtLeast(1),
                    (info.size.height.toLong() * longest / side).toInt().coerceAtLeast(1),
                )
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_HARDWARE
        }
    }.onFailure { AndroidLogger.warn("A wallpaper picture could not be read", it) }.getOrNull()

    /**
     * [spec] as it is drawn on a [width] by [height] area: cropped, zoomed and
     * dimmed, as a hardware bitmap a layer can show. Worker thread.
     */
    fun render(context: Context, spec: WallpaperSpec, width: Int, height: Int): Bitmap? = runCatching {
        val source = ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(directory(context), spec.file))) { decoder, info, _ ->
            val scale = max(width.toFloat() / info.size.width, height.toFloat() / info.size.height) * spec.zoom / 100f
            if (scale < 1f) {
                decoder.setTargetSize(
                    ceil(info.size.width * scale).toInt().coerceAtLeast(1),
                    ceil(info.size.height * scale).toInt().coerceAtLeast(1),
                )
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_HARDWARE
        }
        val crop = WallpaperPlan.crop(source.width, source.height, width, height, spec.x, spec.y, spec.zoom)
        val from = Rect(crop[0].roundToInt(), crop[1].roundToInt(), crop[2].roundToInt(), crop[3].roundToInt())
        val drawn = HardwarePicture.record(width, height) { canvas ->
            canvas.drawBitmap(source, from, RectF(0f, 0f, width.toFloat(), height.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
            if (spec.dim > 0) canvas.drawColor((spec.dim * 255 / 100) shl 24)
        }
        source.recycle()
        drawn
    }.onFailure { AndroidLogger.warn("A wallpaper picture could not be drawn", it) }.getOrNull()

    /** The preview copy of [spec] if it is ready; otherwise null, and [ready] runs once it is. Main thread. */
    fun thumb(context: Context, spec: WallpaperSpec, ready: (() -> Unit)? = null): Thumb? {
        val key = spec.encode()
        thumbs[key]?.let { return it }
        if (key in unreadable) return null
        val already = waiting[key]
        if (already != null) {
            ready?.let(already::add)
            return null
        }
        waiting[key] = listOfNotNull(ready).toMutableList()
        val application = context.applicationContext ?: context
        worker.execute {
            val (screenWidth, screenHeight) = displaySize(application)
            val width = (THUMB_WIDTH * (1f + WallpaperPlan.PARALLAX)).roundToInt()
            val height = (THUMB_WIDTH.toLong() * screenHeight / screenWidth).toInt()
            val made = render(application, spec, width, height)?.let { Thumb(it, average(it)) }
            main.post {
                if (made != null) thumbs[key] = made else unreadable += key
                waiting.remove(key)?.forEach { it() }
            }
        }
        return null
    }

    private fun average(bitmap: Bitmap): Int = runCatching {
        val software = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        val small = Bitmap.createScaledBitmap(software, TINT_SIZE, TINT_SIZE, true)
        var red = 0
        var green = 0
        var blue = 0
        for (x in 0 until TINT_SIZE) {
            for (y in 0 until TINT_SIZE) {
                val pixel = small.getPixel(x, y)
                red += (pixel shr 16) and 0xFF
                green += (pixel shr 8) and 0xFF
                blue += pixel and 0xFF
            }
        }
        val count = TINT_SIZE * TINT_SIZE
        software.recycle()
        small.recycle()
        (0xFF shl 24) or ((red / count) shl 16) or ((green / count) shl 8) or (blue / count)
    }.getOrDefault(0)

    /** Deletes every kept file [used] does not name; asked on the worker, after any import before it. */
    fun deleteUnused(context: Context, used: () -> Set<String>) {
        val application = context.applicationContext ?: context
        worker.execute {
            runCatching {
                val keep = used()
                for (file in directory(application).listFiles().orEmpty()) if (file.name !in keep) file.delete()
            }.onFailure { AndroidLogger.warn("Unused wallpaper pictures could not be deleted", it) }
        }
    }

    private const val DIRECTORY = "ple-wallpapers"
    private const val QUALITY = 92
    private const val LONGEST_SIDE_SCREENS = 1.5f
    private const val THUMB_WIDTH = 540
    private const val MAX_THUMBS = 24
    private const val SAMPLES = 24
    private const val TINT_SIZE = 8

    /** The share of the screen's top and bottom no icon sits in. */
    private const val EDGE = 0.08f
}
