package dev.xgimitv.home.ui

import android.view.View
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.widget.ImageView
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** [text] as a QR code, dark on light: a camera has to read it off the wall. */
fun ImageView.showQr(text: String) {
    val matrix = QRCodeWriter().encode(
        text,
        BarcodeFormat.QR_CODE,
        0,
        0,
        mapOf(EncodeHintType.MARGIN to 4, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M),
    )
    val width = matrix.width
    val pixels = IntArray(width * matrix.height) { if (matrix.get(it % width, it / width)) Color.BLACK else Color.WHITE }
    val bitmap = Bitmap.createBitmap(pixels, width, matrix.height, Bitmap.Config.RGB_565)
    // One pixel per module, scaled up without smoothing.
    setImageDrawable(BitmapDrawable(resources, bitmap).apply { isFilterBitmap = false })
    scaleType = ImageView.ScaleType.FIT_XY
}

/** A code has no expiry of its own; this long after a new one the projector may dream again, which closes it. */
private const val CODE_AWAKE_MS = 15 * 60_000L

/** Keeps the screensaver off [view]'s window while the phone is busy with a code and the remote is not touched. */
internal class KeepAwake(private val view: View) {
    private val expire = Runnable { view.keepScreenOn = false }

    /** A new code is on the screen. */
    fun hold() {
        view.removeCallbacks(expire)
        view.keepScreenOn = true
        view.postDelayed(expire, CODE_AWAKE_MS)
    }

    /** The code is dead. */
    fun release() {
        view.removeCallbacks(expire)
        view.keepScreenOn = false
    }
}
