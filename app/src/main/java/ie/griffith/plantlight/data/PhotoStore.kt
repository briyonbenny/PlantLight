package ie.griffith.plantlight.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException

/**
 * Photos of saved spots live in the app's private files directory.
 * They are never uploaded and are exposed to the camera / share sheet
 * only through a FileProvider URI. Shared copies are re-encoded so
 * location metadata is not included.
 */
class PhotoStore(private val context: Context) {

    private val photosDir: File
        get() = File(context.filesDir, "photos").apply { mkdirs() }

    private val shareDir: File
        get() = File(context.cacheDir, "share").apply { mkdirs() }

    fun newPhotoFile(): File =
        File(photosDir, "spot_${System.currentTimeMillis()}.jpg")

    fun uriFor(file: File): Uri =
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )

    fun uriForPath(path: String): Uri = uriFor(File(path))

    /**
     * Writes one JPEG in cache for the share sheet, with no EXIF
     * (so no location). The picture is rotated first so it still
     * looks the right way up. Call this off the main thread.
     */
    fun copyForShare(path: String): Uri {
        val original = File(path)
        val orientation = readOrientation(original)
        val decoded = BitmapFactory.decodeFile(original.absolutePath)
            ?: throw IOException("Could not read the photo")
        val picture = rotate(decoded, orientation)
        val dest = File(shareDir, "share.jpg")
        dest.outputStream().use { out ->
            if (!picture.compress(Bitmap.CompressFormat.JPEG, 90, out)) {
                throw IOException("Could not write the share photo")
            }
        }
        return uriFor(dest)
    }

    /**
     * Loads a small copy of a photo for the list thumbnails. Only about
     * [sizePx] pixels are decoded, so a big camera photo does not fill
     * memory. Returns null if the file is missing or cannot be read.
     * Call this off the main thread.
     */
    fun loadThumbnail(path: String, sizePx: Int): Bitmap? {
        val file = File(path)
        if (!file.exists()) return null
        return try {
            // First pass only reads the picture size, the second decodes it smaller.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, sizePx)
            }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null
            rotate(decoded, readOrientation(file))
        } catch (e: Exception) {
            Log.e("PhotoStore", "Could not load the thumbnail", e)
            null
        }
    }

    // Biggest power of two that still leaves both sides at least targetPx.
    private fun sampleSizeFor(width: Int, height: Int, targetPx: Int): Int {
        var sample = 1
        while (width / (sample * 2) >= targetPx && height / (sample * 2) >= targetPx) {
            sample *= 2
        }
        return sample
    }

    fun delete(path: String?) {
        if (path.isNullOrBlank()) return
        val file = File(path)
        try {
            if (file.exists() && !file.delete()) {
                Log.w("PhotoStore", "Could not delete the photo file")
            }
        } catch (e: Exception) {
            Log.e("PhotoStore", "Could not delete the photo file", e)
        }
    }

    fun clearAll() {
        photosDir.listFiles()?.forEach { file ->
            delete(file.absolutePath)
        }
    }

    private fun readOrientation(file: File): Int {
        return try {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } catch (e: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun rotate(bitmap: Bitmap, orientation: Int): Bitmap {
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bitmap
        }
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(
            bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true
        )
    }
}
