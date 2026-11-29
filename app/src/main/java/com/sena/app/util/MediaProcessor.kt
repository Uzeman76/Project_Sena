package com.sena.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File

data class PreparedVideo(
    val videoBytes: ByteArray,
    val thumbBytes: ByteArray?,
    val durationSec: Int
)

object MediaProcessor {
    const val MAX_VIDEO_DURATION_SEC = 30
    const val MAX_VIDEO_SIZE_BYTES = 10 * 1024 * 1024 // 10 MB

    fun preparePhotoFromUri(context: Context, uri: Uri, maxDim: Int = 1280): ByteArray? {
        return try {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)

            var sampleSize = 1
            while (opts.outWidth / sampleSize > maxDim * 2 || opts.outHeight / sampleSize > maxDim * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            var bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts) ?: return null

            // Apply EXIF rotation if present
            val rotation = readExifRotation(context, uri)
            if (rotation != 0) {
                val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                if (rotated != bitmap) bitmap.recycle()
                bitmap = rotated
            }

            // Scale down to maxDim if needed
            val longest = maxOf(bitmap.width, bitmap.height)
            if (longest > maxDim) {
                val ratio = maxDim.toFloat() / longest.toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * ratio).toInt().coerceAtLeast(1),
                    (bitmap.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
                if (scaled != bitmap) bitmap.recycle()
                bitmap = scaled
            }

            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
            bitmap.recycle()
            out.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    fun prepareVideoFromUri(context: Context, uri: Uri): Result<PreparedVideo> {
        return try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val durationSec = ((durationMs + 500L) / 1000L).toInt().coerceAtLeast(1)

            if (durationMs > (MAX_VIDEO_DURATION_SEC + 1) * 1000L) {
                retriever.release()
                return Result.failure(
                    IllegalArgumentException("La vidéo dépasse 30 secondes (${durationSec}s). Choisis ou filme une vidéo de 30s max.")
                )
            }

            val frame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            retriever.release()

            val videoBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return Result.failure(IllegalStateException("Impossible de lire la vidéo."))

            if (videoBytes.size > MAX_VIDEO_SIZE_BYTES) {
                val mb = String.format("%.1f", videoBytes.size / (1024.0 * 1024.0))
                return Result.failure(
                    IllegalArgumentException("Vidéo trop lourde ($mb Mo, max 10 Mo). Filme en plus court ou qualité standard.")
                )
            }

            val thumbBytes = frame?.let { bmp ->
                val scaled = scaleBitmap(bmp, 480)
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 75, out)
                if (scaled != bmp) scaled.recycle()
                bmp.recycle()
                out.toByteArray()
            }

            Result.success(PreparedVideo(videoBytes, thumbBytes, durationSec.coerceAtMost(MAX_VIDEO_DURATION_SEC)))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Erreur de lecture vidéo : ${e.message ?: "inconnue"}"))
        }
    }

    fun extractVideoThumbnail(videoFilePath: String): ByteArray? {
        return try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(videoFilePath)
            val frame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            retriever.release()
            frame?.let { bmp ->
                val scaled = scaleBitmap(bmp, 480)
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 75, out)
                if (scaled != bmp) scaled.recycle()
                bmp.recycle()
                out.toByteArray()
            }
        } catch (_: Exception) {
            null
        }
    }

    fun createTempCaptureFile(context: Context, prefix: String, extension: String): File {
        val dir = File(context.cacheDir, "captures").apply { mkdirs() }
        return File(dir, "${prefix}_${System.currentTimeMillis()}.$extension")
    }

    private fun readExifRotation(context: Context, uri: Uri): Int {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        } catch (_: Exception) {
            0
        }
    }

    private fun scaleBitmap(src: Bitmap, maxDim: Int): Bitmap {
        val longest = maxOf(src.width, src.height)
        if (longest <= maxDim) return src
        val ratio = maxDim.toFloat() / longest.toFloat()
        return Bitmap.createScaledBitmap(
            src,
            (src.width * ratio).toInt().coerceAtLeast(1),
            (src.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    }
}
