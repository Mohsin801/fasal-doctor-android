package pk.fasaldoctor.app.core.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Decodes a local JPEG off the main thread, subsampled so its width is close to [targetWidth].
 * Phase 4 can switch thumbnails to Coil; this is enough for the one photo on the result screen.
 */
suspend fun decodeSampledBitmap(path: String, targetWidth: Int): Bitmap? = withContext(Dispatchers.IO) {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0) return@withContext null

    var sampleSize = 1
    while (targetWidth > 0 && bounds.outWidth / (sampleSize * 2) >= targetWidth) sampleSize *= 2
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sampleSize })
}
