package com.basarsoft.connectedyolbil.screens.map.navigation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.util.zip.ZipInputStream

// Rota ikonları için görsel yüklenen kodlar; rehberlik panelini sınırlamaz.
internal val verifiedDriverAlertIconCodes: Set<Int> = setOf(20, 21, 16, 145, 33, 34, 35, 90, 91)

/**
 * Panel ve rota ikonlarının ortak görseli; TABELA_FOTO.zip içindeki SVG'lerden okunur.
 */
internal data class CroppedWarningImage(
    val bitmap: ImageBitmap,
    val widthFraction: Float,
    val heightFraction: Float
)

private val gatewayWarningFileName = Regex("""^(\d+)\.svg$""", RegexOption.IGNORE_CASE)
private val gatewayWarningPngData = Regex(
    """(?:href|xlink:href)\s*=\s*["']data:image/png;base64,([^"']+)["']""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
)

internal object GatewayWarningAssetCache {
    private const val assetName = "TABELA_FOTO.zip"
    private val lock = Any()
    private var indexed = false
    private var pngByCode: Map<Int, ByteArray> = emptyMap()
    private val imageByCode = mutableMapOf<Int, CroppedWarningImage?>()
    private val androidBitmapByCode = mutableMapOf<Int, Bitmap?>()

    fun get(context: Context, code: Int): CroppedWarningImage? = synchronized(lock) {
        if (code < 0) return@synchronized null
        if (imageByCode.containsKey(code)) return@synchronized imageByCode[code]
        ensureIndexed(context)
        val image = pngByCode[code]?.let(::decodeCroppedWarningImage)
        imageByCode[code] = image
        image
    }

    /** Harita ikonları için kırpılmış android bitmap. Zip okuduğu için ana thread'den çağrılmaz. */
    fun androidBitmap(context: Context, code: Int): Bitmap? = synchronized(lock) {
        if (code < 0) return@synchronized null
        if (androidBitmapByCode.containsKey(code)) return@synchronized androidBitmapByCode[code]
        ensureIndexed(context)
        val bitmap = pngByCode[code]?.let(::decodeCroppedAndroidBitmap)
        androidBitmapByCode[code] = bitmap
        bitmap
    }

    /** Görseli bulunan bütün uyarı kodları. Zip okuduğu için ana thread'den çağrılmaz. */
    fun codes(context: Context): Set<Int> = synchronized(lock) {
        ensureIndexed(context)
        pngByCode.keys.toSet()
    }

    private fun ensureIndexed(context: Context) {
        if (indexed) return
        pngByCode = buildIndex(context)
        indexed = true
    }

    private fun buildIndex(context: Context): Map<Int, ByteArray> = runCatching {
        val index = mutableMapOf<Int, ByteArray>()
        context.assets.open(assetName).use { assetStream ->
            ZipInputStream(assetStream.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    try {
                        if (entry.isDirectory) continue
                        val fileMatch = gatewayWarningFileName.matchEntire(entry.name.substringAfterLast('/'))
                            ?: continue
                        val code = fileMatch.groupValues[1].toIntOrNull() ?: continue
                        val svg = zip.readBytes().toString(Charsets.UTF_8)
                        val encodedPng = gatewayWarningPngData.find(svg)?.groupValues?.get(1) ?: continue
                        runCatching { Base64.decode(encodedPng, Base64.DEFAULT) }
                            .getOrNull()
                            ?.let { index[code] = it }
                    } finally {
                        zip.closeEntry()
                    }
                }
            }
        }
        index
    }.getOrElse { emptyMap() }
}

private fun decodeCroppedWarningImage(png: ByteArray): CroppedWarningImage? =
    runCatching {
        val source = decodeSource(png) ?: return@runCatching null
        val bounds = opaqueBounds(source) ?: return@runCatching null
        val cropped = crop(source, bounds)
        val originalMaxDimension = maxOf(source.width, source.height).toFloat()
        CroppedWarningImage(
            bitmap = cropped.asImageBitmap(),
            widthFraction = cropped.width / originalMaxDimension,
            heightFraction = cropped.height / originalMaxDimension
        )
    }.getOrNull()

private fun decodeCroppedAndroidBitmap(png: ByteArray): Bitmap? =
    runCatching {
        val source = decodeSource(png) ?: return@runCatching null
        val bounds = opaqueBounds(source) ?: return@runCatching null
        crop(source, bounds)
    }.getOrNull()

private fun decodeSource(png: ByteArray): Bitmap? = BitmapFactory.decodeByteArray(
    png,
    0,
    png.size,
    BitmapFactory.Options().apply {
        inPreferredConfig = Bitmap.Config.ARGB_8888
        inMutable = true
        inScaled = false
    }
)

/** Saydam kenarları atar; görsellerin tabela içinde ortalanmış kalmasını sağlar. */
private fun opaqueBounds(source: Bitmap): IntArray? {
    val pixels = IntArray(source.width * source.height)
    source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
    var left = source.width
    var top = source.height
    var right = -1
    var bottom = -1
    pixels.forEachIndexed { index, pixel ->
        if (pixel ushr 24 != 0) {
            val x = index % source.width
            val y = index / source.width
            if (x < left) left = x
            if (x > right) right = x
            if (y < top) top = y
            if (y > bottom) bottom = y
        }
    }
    if (right < left || bottom < top) return null
    return intArrayOf(
        (left - 1).coerceAtLeast(0),
        (top - 1).coerceAtLeast(0),
        (right + 1).coerceAtMost(source.width - 1),
        (bottom + 1).coerceAtMost(source.height - 1)
    )
}

private fun crop(source: Bitmap, bounds: IntArray): Bitmap {
    val (left, top, right, bottom) = bounds
    val width = right - left + 1
    val height = bottom - top + 1
    return if (width == source.width && height == source.height) source
    else Bitmap.createBitmap(source, left, top, width, height)
}

private operator fun IntArray.component1() = this[0]
private operator fun IntArray.component2() = this[1]
private operator fun IntArray.component3() = this[2]
private operator fun IntArray.component4() = this[3]
