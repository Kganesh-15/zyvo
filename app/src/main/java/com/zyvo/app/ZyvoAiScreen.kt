package com.zyvo.app

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.concurrent.atomic.AtomicBoolean

@Composable
internal fun ZyvoAiScreen(
    context: Context,
    api: ZyvoApiClient,
    token: String
) {
    var mode by remember { mutableStateOf("Story") }
    var prompt by remember { mutableStateOf("") }
    var referenceImage by remember { mutableStateOf<Uri?>(null) }
    var duration by remember { mutableIntStateOf(5) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var generatedStory by remember { mutableStateOf<String?>(null) }
    var generatedMediaUrl by remember { mutableStateOf<String?>(null) }
    var activeJobId by remember { mutableStateOf<String?>(null) }
    var jobStatus by remember { mutableStateOf<String?>(null) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        referenceImage = uri
        message = null
    }

    fun startVideoJob(imageUrl: String?) {
        api.startVideoGeneration(token, prompt, duration, imageUrl) { result ->
            result.fold(
                onSuccess = {
                    jobStatus = "queued"
                    activeJobId = it
                },
                onFailure = {
                    busy = false
                    message = it.message ?: "Video generation could not start."
                }
            )
        }
    }

    DisposableEffect(activeJobId) {
        val jobId = activeJobId
        if (jobId == null) {
            onDispose { }
        } else {
            val active = AtomicBoolean(true)
            val poller = object : Runnable {
                override fun run() {
                    if (!active.get()) return
                    api.aiJob(token, jobId) { result ->
                        if (!active.get()) return@aiJob
                        result.fold(
                            onSuccess = { job ->
                                jobStatus = job.status
                                when (job.status) {
                                    "done" -> {
                                        generatedMediaUrl = job.mediaUrl
                                        busy = false
                                    }
                                    "failed" -> {
                                        message = job.error ?: "Video generation failed."
                                        busy = false
                                    }
                                    else -> mainHandler.postDelayed(this, 4000)
                                }
                            },
                            onFailure = {
                                message = it.message ?: "Video status could not be checked."
                                busy = false
                            }
                        )
                    }
                }
            }
            mainHandler.post(poller)
            onDispose {
                active.set(false)
                mainHandler.removeCallbacks(poller)
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("AI Studio", color = ZyvoTextPrimary, fontWeight = FontWeight.Bold, fontSize = 21.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Story", "Image", "Video").forEach { option ->
                Button(
                    onClick = {
                        mode = option
                        message = null
                        generatedStory = null
                        generatedMediaUrl = null
                        activeJobId = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (mode == option) ZyvoPurple else ZyvoPanelLight
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) { Text(option) }
            }
        }
        Text(
            when (mode) {
                "Story" -> "Describe your idea and generate a story."
                "Image" -> "Describe the image you want to create."
                else -> "Describe a video scene; generation may take several minutes."
            },
            color = ZyvoMuted,
            fontSize = 13.sp
        )
        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it.take(4000) },
            label = { Text("Your idea") },
            minLines = 4,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = ZyvoTextPrimary,
                unfocusedTextColor = ZyvoTextPrimary,
                focusedBorderColor = ZyvoPurple,
                unfocusedBorderColor = ZyvoPanelLight,
                focusedLabelColor = ZyvoBlue,
                unfocusedLabelColor = ZyvoMuted,
                cursorColor = ZyvoBlue
            )
        )

        if (mode == "Video") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 8, 10).forEach { seconds ->
                    Button(
                        onClick = { duration = seconds },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (duration == seconds) ZyvoBlue else ZyvoPanelLight
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) { Text("$seconds sec") }
                }
            }
            Button(
                onClick = {
                    imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = ZyvoPanelLight)
            ) {
                Text(if (referenceImage == null) "Add reference image (optional)" else "Change reference image")
            }
            if (referenceImage != null) {
                Text("Reference image selected", color = ZyvoBlue, fontSize = 12.sp)
            }
        }

        Button(
            onClick = {
                busy = true
                message = null
                generatedStory = null
                generatedMediaUrl = null
                activeJobId = null
                when (mode) {
                    "Story" -> api.generateStory(token, prompt) { result ->
                        result.fold(
                            onSuccess = { generatedStory = it; busy = false },
                            onFailure = { message = it.message ?: "Story generation failed."; busy = false }
                        )
                    }
                    "Image" -> api.generateImage(token, prompt) { result ->
                        result.fold(
                            onSuccess = { generatedMediaUrl = it.mediaUrl; busy = false },
                            onFailure = { message = it.message ?: "Image generation failed."; busy = false }
                        )
                    }
                    else -> {
                        val reference = referenceImage
                        if (reference == null) {
                            startVideoJob(null)
                        } else {
                            api.uploadMedia(context, reference, token) { uploadResult ->
                                uploadResult.fold(
                                    onSuccess = { startVideoJob(it.mediaUrl) },
                                    onFailure = {
                                        busy = false
                                        message = it.message ?: "Reference image upload failed."
                                    }
                                )
                            }
                        }
                    }
                }
            },
            enabled = !busy && prompt.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = ZyvoPurple)
        ) {
            if (busy) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(if (jobStatus == null) "Generating..." else "Video: $jobStatus")
            } else {
                Text("Generate $mode")
            }
        }

        message?.let { Text(it, color = Color(0xFFFF7C8B), fontSize = 13.sp) }
        generatedStory?.let {
            Surface(color = ZyvoPanel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Text(it, color = ZyvoTextPrimary, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(16.dp))
            }
        }
        generatedMediaUrl?.let {
            if (mode == "Video") ZyvoVideo(it)
            if (mode == "Image") ZyvoImagePreview(it, "AI-generated image")
            Surface(color = ZyvoPanel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Text("Generated media saved: $it", color = ZyvoBlue, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
            }
        }
    }

}
