package pk.fasaldoctor.app.data.local.files

import android.content.Context
import android.graphics.Bitmap
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import pk.fasaldoctor.app.core.common.IoDispatcher
import pk.fasaldoctor.app.data.ml.ImagePreprocessor
import pk.fasaldoctor.app.domain.repository.ScanImageStore
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Scan photos in app-internal storage: files/scans/{id}.jpg, upright and downscaled to
 * [MAX_SIDE] px. Internal storage is private to the app, and the folder is excluded from cloud
 * backup (backup_rules.xml, data_extraction_rules.xml).
 */
@Singleton
class ImageStorage @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ScanImageStore {

    private val scansDir: File
        get() = File(context.filesDir, SCANS_DIR).apply { mkdirs() }

    override suspend fun import(sourceUri: String, scanId: String): String = withContext(io) {
        val uri = sourceUri.toUri()
        val bitmap = ImagePreprocessor.decodeUpright(
            open = {
                context.contentResolver.openInputStream(uri)
                    ?: throw FileNotFoundException("Cannot open $sourceUri")
            },
            maxSide = MAX_SIDE,
        )
        val file = File(scansDir, "$scanId.jpg")
        try {
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        } finally {
            bitmap.recycle()
        }
        file.absolutePath
    }

    override suspend fun delete(scanId: String) {
        withContext(NonCancellable + io) { File(scansDir, "$scanId.jpg").delete() }
    }

    private companion object {
        const val SCANS_DIR = "scans"
        const val MAX_SIDE = 1280
        const val JPEG_QUALITY = 90
    }
}
