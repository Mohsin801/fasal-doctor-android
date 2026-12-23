package pk.fasaldoctor.app.domain.repository

/** Scan photos in app-internal storage (files/scans/{id}.jpg). They never leave the device. */
interface ScanImageStore {

    /**
     * Reads the image at [sourceUri] (camera file or Photo Picker content URI), applies its EXIF
     * rotation, downscales it and saves it as the photo for [scanId]. Returns the saved file path.
     */
    suspend fun import(sourceUri: String, scanId: String): String

    suspend fun delete(scanId: String)
}
