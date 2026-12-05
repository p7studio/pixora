package com.example.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

object CoverImageStorage {
    private const val COVERS_DIR = "book_covers"
    private const val MAX_DIMENSION_PX = 640

    private val memoryCache = object : LruCache<String, ImageBitmap>(24) {}

    fun getCached(path: String): ImageBitmap? {
        if (path.isBlank()) return null
        return synchronized(memoryCache) { memoryCache.get(path) }
    }

    suspend fun loadCoverBitmap(path: String): ImageBitmap? {
        if (path.isBlank()) return null
        getCached(path)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val file = File(path)
                if (!file.exists() || !file.isFile) return@runCatching null
                val bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: return@runCatching null
                val imageBitmap = bitmap.asImageBitmap()
                synchronized(memoryCache) {
                    memoryCache.put(path, imageBitmap)
                }
                imageBitmap
            }.getOrNull()
        }
    }

    suspend fun importGalleryCover(context: Context, uri: Uri): String? {
        return withContext(Dispatchers.IO) {
            runCatching {
                val coversDir = File(context.filesDir, COVERS_DIR).apply { mkdirs() }
                val decoded = decodeScaledBitmap(context, uri, MAX_DIMENSION_PX) ?: return@runCatching null
                val outFile = File(coversDir, "cover_${UUID.randomUUID()}.jpg")
                FileOutputStream(outFile).use { stream ->
                    decoded.compress(Bitmap.CompressFormat.JPEG, 86, stream)
                }
                decoded.recycle()
                outFile.absolutePath
            }.getOrNull()
        }
    }

    fun deleteOwnedCoverFile(context: Context, path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val coversDir = File(context.filesDir, COVERS_DIR).canonicalFile
            val target = File(path).canonicalFile
            if (target.parentFile == coversDir && target.exists()) {
                synchronized(memoryCache) { memoryCache.remove(path) }
                target.delete()
            }
        }
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri, maxDimPx: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val width = info.size.width.coerceAtLeast(1)
                val height = info.size.height.coerceAtLeast(1)
                val largest = maxOf(width, height)
                if (largest > maxDimPx) {
                    val scale = maxDimPx.toFloat() / largest.toFloat()
                    decoder.setTargetSize(
                        (width * scale).toInt().coerceAtLeast(1),
                        (height * scale).toInt().coerceAtLeast(1),
                    )
                }
            }
        }

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val rawW = boundsOpts.outWidth.coerceAtLeast(1)
        val rawH = boundsOpts.outHeight.coerceAtLeast(1)
        var sampleSize = 1
        while (maxOf(rawW / sampleSize, rawH / sampleSize) > maxDimPx * 2) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }
}
