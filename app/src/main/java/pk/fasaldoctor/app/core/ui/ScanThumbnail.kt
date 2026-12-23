package pk.fasaldoctor.app.core.ui

import android.widget.ImageView
import coil3.dispose
import coil3.load
import coil3.request.crossfade
import pk.fasaldoctor.app.R
import java.io.File

/** Loads a scan photo from app-internal storage, downsampled to the view (Coil caches it). */
fun ImageView.loadScanPhoto(path: String) {
    if (path.isEmpty()) {
        dispose() // a recycled view may still be loading another scan's photo
        showNoPhoto()
        return
    }
    scaleType = ImageView.ScaleType.CENTER_CROP
    load(File(path)) { crossfade(true) }
}

/**
 * A small camera icon instead of the photo: the photo was removed, or the scan was restored from
 * the cloud on another phone (photos never leave the phone that took them).
 */
fun ImageView.showNoPhoto() {
    scaleType = ImageView.ScaleType.CENTER
    setImageResource(R.drawable.ic_photo_camera)
}
