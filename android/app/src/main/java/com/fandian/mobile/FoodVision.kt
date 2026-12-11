package com.fandian.mobile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class PortionEstimate(val grams: Int, val from: Int, val to: Int, val source: String)

data class PlateReading(val area: Double, val rim: Int, val variation: Double)
internal data class Calibration(val plate: PlateReading, val grams: Int)

internal object PortionMath {
    fun estimate(plate: PlateReading, calibrations: List<Calibration>): Int? {
        val similar = calibrations.filter { plate.compatibleWith(it.plate) }.sortedBy { it.plate.area }
        if (similar.isEmpty()) return null
        val closest = similar.minBy { abs(it.plate.area - plate.area) }
        if (abs(closest.plate.area - plate.area) < 0.012) return closest.grams
        val usable = similar.zipWithNext().filter { (lower, upper) ->
            upper.grams > lower.grams && upper.plate.area - lower.plate.area >= 0.04
        }
        usable.firstOrNull { (lower, upper) -> plate.area in lower.plate.area..upper.plate.area }
            ?.let { (lower, upper) ->
                val fraction = (plate.area - lower.plate.area) / (upper.plate.area - lower.plate.area)
                return (((lower.grams + fraction * (upper.grams - lower.grams)) / 5).roundToInt() * 5)
                    .coerceAtLeast(5)
            }
        if (usable.isNotEmpty()) return null
        val ratio = plate.area / closest.plate.area
        if (ratio !in 0.60..1.55) return null
        return ((closest.grams * ratio / 5).roundToInt() * 5).coerceAtLeast(5)
    }
}

class FoodVision(private val context: Context) {
    private val referencePlates = object : LinkedHashMap<String, PlateReading>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PlateReading>?) = size > 32
    }

    @Synchronized
    fun estimate(bitmap: Bitmap, dish: VisionDish): PortionEstimate? {
        val hasReal = dish.references.any { !it.sample }
        val photos = when {
            hasReal -> dish.references.filter { !it.sample }
            dish.references.isNotEmpty() -> dish.references
            dish.photo.isNotBlank() && dish.grams != null -> listOf(PhotoRef(dish.photo, dish.grams))
            else -> return null
        }
        val query = readPlate(bitmap)
        val values = photos.mapNotNull { photo ->
            reference(photo.path)?.let { Calibration(it, photo.grams) }
        }
        val grams = PortionMath.estimate(query, values) ?: return null
        // Show an approximate display range. It is not a confidence interval.
        val delta = if (hasReal && values.size > 1) 0.15 else 0.25
        return PortionEstimate(
            grams, (grams * (1 - delta)).roundToInt().coerceAtLeast(1),
            (grams * (1 + delta)).roundToInt(),
            if (hasReal) "与店铺称重照比较" else if (photos.any { it.sample }) "与示例份量照比较" else "与标准份照片比较"
        )
    }

    private fun reference(path: String): PlateReading? {
        referencePlates[path]?.let { return it }
        val image = PhotoFiles.read(context, path) ?: return null
        return readPlate(image).also { referencePlates[path] = it }
    }

    companion object {
        internal fun readPlate(bitmap: Bitmap): PlateReading {
            val square = centerSquare(bitmap, 96)
            val rimPixels = mutableListOf<Int>()
            val interior = mutableListOf<Int>()
            for (y in 5 until 91) for (x in 5 until 91) {
                val distance = (x - 47.5) * (x - 47.5) + (y - 47.5) * (y - 47.5)
                when {
                    distance < 32 * 32 -> interior.add(square.getPixel(x, y))
                    distance in (32 * 32.0)..(39 * 39.0) -> rimPixels.add(square.getPixel(x, y))
                }
            }
            val r = rimPixels.map(Color::red).sorted()[rimPixels.size / 2]
            val g = rimPixels.map(Color::green).sorted()[rimPixels.size / 2]
            val b = rimPixels.map(Color::blue).sorted()[rimPixels.size / 2]
            val rim = Color.rgb(r, g, b)
            val variation = rimPixels.map { colorDistance(it, rim) }.sorted()[rimPixels.size * 3 / 4]
            val threshold = max(17.0, variation * 2.1)
            val area = interior.count { colorDistance(it, rim) > threshold }.toDouble() / interior.size
            return PlateReading(area, rim, variation)
        }
    }
}

internal fun PlateReading.compatibleWith(other: PlateReading): Boolean =
    variation <= 60 && other.variation <= 60 && area in 0.035..0.96 && other.area in 0.035..0.96 &&
        colorDistance(rim, other.rim) < 63

private fun colorDistance(first: Int, second: Int): Double {
    val r = ((first ushr 16) and 255) - ((second ushr 16) and 255)
    val g = ((first ushr 8) and 255) - ((second ushr 8) and 255)
    val b = (first and 255) - (second and 255)
    return sqrt((r * r + g * g + b * b) / 3.0)
}

private fun centerSquare(image: Bitmap, size: Int): Bitmap {
    val axis = minOf(image.width, image.height)
    val square = Bitmap.createBitmap(image, (image.width - axis) / 2, (image.height - axis) / 2, axis, axis)
    return Bitmap.createScaledBitmap(square, size, size, true)
}

object PhotoFiles {
    fun fromUri(context: Context, uri: Uri): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val edge = max(info.size.width, info.size.height)
            if (edge > 1024) decoder.setTargetSize(
                (info.size.width * 1024.0 / edge).roundToInt().coerceAtLeast(1),
                (info.size.height * 1024.0 / edge).roundToInt().coerceAtLeast(1)
            )
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }.getOrNull()

    fun read(context: Context, path: String): Bitmap? {
        if (path.isBlank()) return null
        return runCatching {
            if (path.startsWith("cache/")) BitmapFactory.decodeFile(File(context.cacheDir, path.removePrefix("cache/")).path)
            else if (path.startsWith("local/")) BitmapFactory.decodeFile(File(context.filesDir, path).path)
            else context.assets.open(path).use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }

    fun persistDraft(context: Context, image: Bitmap): String {
        val file = File.createTempFile("draft-", ".jpg", context.cacheDir)
        file.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
        return "cache/${file.name}"
    }

    fun persist(context: Context, image: Bitmap): String {
        val path = "local/${newId()}.jpg"
        val file = File(context.filesDir, path)
        check(file.parentFile!!.isDirectory || file.parentFile!!.mkdirs())
        file.outputStream().use { stream -> check(image.compress(Bitmap.CompressFormat.JPEG, 86, stream)) }
        return path
    }
}
