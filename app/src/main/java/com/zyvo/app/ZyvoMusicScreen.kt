package com.zyvo.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import java.io.File
import java.util.UUID

@Composable
internal fun ZyvoMusicScreen(context: Context, api: ZyvoApiClient, token: String) {
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recordingFile by remember { mutableStateOf<File?>(null) }
    var recording by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var stopRecording: () -> Unit = {}

    fun beginRecording() {
        val file = File(context.cacheDir, "zyvo-${UUID.randomUUID()}.m4a")
        val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        try {
            mediaRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(128000)
                setMaxDuration(120_000)
                setOutputFile(file.absolutePath)
                setOnInfoListener { _, what, _ ->
                    if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) stopRecording()
                }
                prepare()
                start()
            }
            recorder = mediaRecorder
            recordingFile = file
            recording = true
            message = "Recording started. Stop when you are ready to share."
        } catch (error: Exception) {
            mediaRecorder.release()
            file.delete()
            message = error.message ?: "The microphone recording could not start."
        }
    }

    stopRecording = {
        val activeRecorder = recorder
        val file = recordingFile
        recorder = null
        recordingFile = null
        recording = false
        if (activeRecorder != null && file != null) {
            val recordingError = try {
                activeRecorder.stop()
                null
            } catch (error: RuntimeException) {
                error
            }
            activeRecorder.release()
            if (recordingError != null) {
                file.delete()
                message = recordingError.message ?: "The recording was too short to save."
            } else {
                uploading = true
                message = "Uploading your recording..."
                api.uploadMediaFile(file, "audio/mp4", token) { uploadResult ->
                    uploadResult.fold(
                        onSuccess = { media ->
                            api.createPost(token, "", "audio", media.mediaUrl, "music") { postResult ->
                                postResult.fold(
                                    onSuccess = {
                                        file.delete()
                                        uploading = false
                                        reloadKey += 1
                                        message = "Your audio is now on Zyvo."
                                    },
                                    onFailure = {
                                        file.delete()
                                        uploading = false
                                        message = it.message ?: "The audio uploaded, but could not be shared."
                                    }
                                )
                            }
                        },
                        onFailure = {
                            file.delete()
                            uploading = false
                            message = it.message ?: "The recording could not be uploaded."
                        }
                    )
                }
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) beginRecording()
        else message = "Allow microphone access to record audio."
    }

    val audioPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            uploading = true
            message = "Uploading audio..."
            api.uploadMedia(context, uri, token) { uploadResult ->
                uploadResult.fold(
                    onSuccess = { media ->
                        if (!media.contentType.startsWith("audio/")) {
                            uploading = false
                            message = "Choose an MP3 or M4A audio file."
                        } else {
                            api.createPost(token, "", "audio", media.mediaUrl, "music") { postResult ->
                                postResult.fold(
                                    onSuccess = {
                                        uploading = false
                                        reloadKey += 1
                                        message = "Your track is now on Zyvo."
                                    },
                                    onFailure = {
                                        uploading = false
                                        message = it.message ?: "The audio uploaded, but could not be shared."
                                    }
                                )
                            }
                        }
                    },
                    onFailure = {
                        uploading = false
                        message = it.message ?: "The audio could not be uploaded."
                    }
                )
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            recorder?.release()
            recordingFile?.delete()
        }
    }

    Column(
        modifier = Modifier.background(ZyvoBackground),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ZyvoSpotifyCatalog(api, token, context) { message = it }
        Surface(color = ZyvoPanel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Record or share a track", color = ZyvoTextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("Record up to two minutes or choose an MP3/M4A file.", color = ZyvoMuted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (recording) {
                                stopRecording()
                            } else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                beginRecording()
                            } else {
                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        enabled = !uploading,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (recording) Color(0xFFB3263E) else ZyvoPurple
                        )
                    ) {
                        Text(if (recording) "Stop & share" else "Record audio")
                    }
                    Button(
                        onClick = { audioPicker.launch(arrayOf("audio/mpeg", "audio/mp4")) },
                        enabled = !recording && !uploading,
                        colors = ButtonDefaults.buttonColors(containerColor = ZyvoPanelLight),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) { Text("Choose audio") }
                }
                if (uploading) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(color = ZyvoBlue, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        Text("Working...", color = ZyvoMuted, fontSize = 12.sp)
                    }
                }

                message?.let { Text(it, color = ZyvoMuted, fontSize = 12.sp) }
            }
        }
        ZyvoFeedScreen(
            api = api,
            token = token,
            contentType = "audio",
            allowTextPosts = false,
            modifier = Modifier.weight(1f),
            reloadKey = reloadKey
        )
    }
}

@Composable
private fun ZyvoSpotifyCatalog(
    api: ZyvoApiClient,
    token: String,
    context: Context,
    onMessage: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var tracks by remember { mutableStateOf(emptyList<ZyvoSpotifyTrack>()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Surface(
        color = ZyvoPanel,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Spotify catalog", color = ZyvoTextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(
                "Search Spotify’s catalog and play through Spotify. Your own uploaded tracks remain below.",
                color = ZyvoMuted,
                fontSize = 12.sp
            )
            ZyvoField(query, { query = it.take(100) }, "Track, artist, or album", singleLine = true)
            Button(
                onClick = {
                    if (query.trim().length < 2) {
                        error = "Enter at least two characters to search."
                    } else {
                        loading = true
                        error = null
                        tracks = emptyList()
                        api.searchSpotify(token, query.trim()) { result ->
                            result.fold(
                                onSuccess = { tracks = it; loading = false },
                                onFailure = {
                                    error = it.message ?: "Spotify search could not be completed."
                                    loading = false
                                }
                            )
                        }
                    }
                },
                enabled = !loading,
                colors = ButtonDefaults.buttonColors(containerColor = ZyvoPurple)
            ) { Text(if (loading) "Searching..." else "Search Spotify") }
            if (loading) CircularProgressIndicator(color = ZyvoBlue, strokeWidth = 2.dp)
            error?.let { Text(it, color = Color(0xFFFF7C8B), fontSize = 12.sp) }
            if (!loading && error == null && tracks.isNotEmpty()) {
                tracks.forEach { track ->
                    Surface(color = ZyvoPanelLight, shape = RoundedCornerShape(12.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(track.title, color = ZyvoTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text(track.artists.joinToString(", "), color = ZyvoMuted, fontSize = 11.sp)
                                Text(track.album, color = ZyvoMuted, fontSize = 10.sp)
                            }
                            Button(
                                onClick = {
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(track.spotifyUrl)))
                                    } catch (_: ActivityNotFoundException) {
                                        onMessage("No app can open Spotify links on this device.")
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = ZyvoBlue),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp)
                            ) { Text("Play", fontSize = 11.sp) }
                        }
                    }
                }
            } else if (!loading && error == null && query.isNotBlank()) {
                Text("No Spotify results yet. Search for a track or artist.", color = ZyvoMuted, fontSize = 12.sp)
            }
        }
    }
}
