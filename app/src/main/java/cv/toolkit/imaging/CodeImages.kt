package cv.toolkit.imaging

import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.WriterException
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

private const val DARK = 0xFF000000.toInt()
private const val LIGHT = 0xFFFFFFFF.toInt()

class CodePicture(val size: PixelSize, val pixels: IntArray)

fun drawCode(content: String, format: BarcodeFormat, width: Int, height: Int): Bitmap {
    val picture = codePicture(content, format, width, height)
    return Bitmap.createBitmap(picture.pixels, picture.size.width, picture.size.height, Bitmap.Config.RGB_565)
}

/**
 * Draws a code with whole pixels for every bar and the empty border scanners need. The picture
 * grows past [width] and [height] when the code has more bars than would fit.
 */
fun codePicture(content: String, format: BarcodeFormat, width: Int, height: Int): CodePicture {
    val code = encodeCode(content, format)
    val isLinear = code.height == 1
    val border = quietZone(format)
    val across = code.width + 2 * border
    val down = if (isLinear) 1 else code.height + 2 * border
    val module = (if (isLinear) width / across else minOf(width / across, height / down)).coerceAtLeast(1)
    val size = PixelSize(maxOf(width, across * module), maxOf(height, down * module))
    val left = (size.width - code.width * module) / 2
    val top = (size.height - code.height * module) / 2

    val pixels = IntArray(size.width * size.height) { LIGHT }
    for (y in 0 until size.height) {
        val row = if (isLinear) 0 else Math.floorDiv(y - top, module)
        if (row !in 0 until code.height) continue
        for (x in 0 until code.width * module) {
            if (code.get(x / module, row)) pixels[y * size.width + left + x] = DARK
        }
    }
    return CodePicture(size, pixels)
}

/** Empty border on each side, counted in the narrowest bar of the code. */
private fun quietZone(format: BarcodeFormat): Int = when (format) {
    BarcodeFormat.QR_CODE -> 4
    BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC, BarcodeFormat.PDF_417 -> 2
    else -> 10
}

/** The code at one pixel per module, without a border. Barcodes made of bars are one pixel high. */
private fun encodeCode(content: String, format: BarcodeFormat): BitMatrix {
    val hints = mutableMapOf<EncodeHintType, Any>(EncodeHintType.MARGIN to 0)
    if (content.any { it.code > 127 }) {
        hints[EncodeHintType.CHARACTER_SET] = "UTF-8"
        // The plain Data Matrix encoder only knows Western European letters.
        hints[EncodeHintType.DATA_MATRIX_COMPACT] = true
    }
    // The strongest error correction that still fits the text.
    val corrections = if (format == BarcodeFormat.QR_CODE) {
        listOf(ErrorCorrectionLevel.H, ErrorCorrectionLevel.Q, ErrorCorrectionLevel.M, ErrorCorrectionLevel.L)
    } else {
        listOf(null)
    }
    for (correction in corrections) {
        if (correction != null) hints[EncodeHintType.ERROR_CORRECTION] = correction
        try {
            return MultiFormatWriter().encode(content, format, 1, 1, hints)
        } catch (_: WriterException) {
            continue
        } catch (_: IllegalArgumentException) {
            continue
        }
    }
    throw ImageProblem("This is too much text for the code. Shorten it.")
}
