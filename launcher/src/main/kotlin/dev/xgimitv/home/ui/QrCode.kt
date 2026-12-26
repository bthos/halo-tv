package dev.xgimitv.home.ui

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
