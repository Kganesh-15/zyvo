package com.zyvo.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private const val MAX_PREVIEW_BYTES = 10 * 1024 * 1024
private val imageExecutor = Executors.newFixedThreadPool(2)
private val imageMainHandler = Handler(Looper.getMainLooper())

@Composable
internal fun ZyvoImagePreview(
    mediaUrl: String,
    description: String,
    modifier: Modifier = Modifier.fillMaxWidth().height(220.dp)
) {
    val baseUrl = BuildConfig.ZYVO_API_BASE_URL.trimEnd('/')
    val absoluteUrl = if (mediaUrl.startsWith("https://")) mediaUrl else "$baseUrl$mediaUrl"
    var bitmap by remember(absoluteUrl) { mutableStateOf<Bitmap?>(null) }
    var error by remember(absoluteUrl) { mutableStateOf<String?>(null) }

    DisposableEffect(absoluteUrl) {
        val active = AtomicBoolean(true)
        val task = imageExecutor.submit {
            try {
                val connection = URL(absoluteUrl).openConnection() as HttpURLConnection
                connection.connectTimeout = 10_000
                connection.readTimeout = 20_000
                try {
                    if (connection.responseCode !in 200..299) {
                        throw IOException("The image could not be loaded (HTTP ${connection.responseCode}).")
                    }
                    val contentLength = connection.contentLengthLong
                    if (contentLength > MAX_PREVIEW_BYTES) {
                        throw IOException("This image is too large to preview in the app.")
                    }
                    val bytes = connection.inputStream.use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > MAX_PREVIEW_BYTES) {
                                throw IOException("This image is too large to preview in the app.")
                            }
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    }
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                        throw IOException("The uploaded file is not a readable image.")
                    }
                    var sampleSize = 1
                    while (bounds.outWidth / sampleSize > 2048 || bounds.outHeight / sampleSize > 2048) {
                        sampleSize *= 2
                    }
                    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                        ?: throw IOException("The image could not be decoded.")
                    if (active.get()) imageMainHandler.post { if (active.get()) bitmap = decoded }
                } finally {
                    connection.disconnect()
                }
            } catch (exception: Exception) {
                if (active.get()) {
                    imageMainHandler.post {
                        if (active.get()) error = exception.message ?: "The image could not be loaded."
                    }
                }
            }
        }
        onDispose {
            active.set(false)
            task.cancel(true)
        }
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        when {
            bitmap != null -> Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = description,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            error != null -> Text(error.orEmpty(), color = Color(0xFFFF7C8B), fontSize = 12.sp)
            else -> CircularProgressIndicator(color = ZyvoBlue)
        }
    }
}
