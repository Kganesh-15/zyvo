package com.zyvo.app

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val FLOW_UPLOAD = "upload"
private const val FLOW_EXTERNAL = "external"

@Composable
internal fun ZyvoCreateScreen(
    context: Context,
    api: ZyvoApiClient,
    token: String,
    onPublished: (isVideo: Boolean) -> Unit
) {
    // null = chooser screen, otherwise FLOW_UPLOAD or FLOW_EXTERNAL
    var flow by remember { mutableStateOf<String?>(null) }
    var selectedMedia by remember { mutableStateOf<Uri?>(null) }
    var thumbnail by remember { mutableStateOf<Uri?>(null) }
    var externalUrl by remember { mutableStateOf("") }
    var caption by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var tagsText by remember { mutableStateOf("") }
    var visibility by remember { mutableStateOf("public") }
    var selectedCategorySlug by remember { mutableStateOf<String?>(null) }
    var selectedSubcategory by remember { mutableStateOf<String?>(null) }
    var categoryMenuExpanded by remember { mutableStateOf(false) }
    var subcategoryMenuExpanded by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        selectedMedia = uri
        message = null
    }
    val thumbnailPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        thumbnail = uri
        message = null
    }

    val selectedIsVideo = remember(selectedMedia) {
        selectedMedia?.let { isVideoSelection(context, it) } == true
    }
    val tags = parseTagInput(tagsText)
    val titleOk = title.trim().length in 3..120
    val canPublish = !uploading && when (flow) {
        FLOW_EXTERNAL -> externalUrl.isNotBlank() && titleOk && detectPlatform(externalUrl) == "YouTube"
        FLOW_UPLOAD -> when {
            selectedMedia == null -> caption.isNotBlank()
            selectedIsVideo -> titleOk
            else -> true
        }
        else -> false
    }

    fun publishExternal() {
        val url = externalUrl.trim()
        fun createExternal(thumbnailUrl: String?) {
            api.createExternalVideo(
                token = token,
                url = url,
                title = title.trim(),
                description = caption.trim(),
                thumbnailUrl = thumbnailUrl,
                category = selectedCategorySlug,
                subcategory = selectedSubcategory,
                tags = tags,
                visibility = visibility
            ) { result ->
                result.fold(
                    onSuccess = { uploading = false; onPublished(true) },
                    onFailure = {
                        uploading = false
                        message = it.message ?: "The external video could not be published."
                    }
                )
            }
        }
        val thumbUri = thumbnail
        if (thumbUri == null) {
            createExternal(null)
        } else {
            api.uploadMedia(context, thumbUri, token) { uploadResult ->
                uploadResult.fold(
                    onSuccess = { createExternal(it.mediaUrl) },
                    onFailure = {
                        uploading = false
                        message = it.message ?: "Thumbnail upload failed."
                    }
                )
            }
        }
    }

    fun finishPost(result: Result<ZyvoPost>, isVideo: Boolean) {
        result.fold(
            onSuccess = { uploading = false; onPublished(isVideo) },
            onFailure = {
                uploading = false
                message = it.message ?: "Media uploaded, but the post could not be published."
            }
        )
    }

    fun publishUpload() {
        val uri = selectedMedia
        if (uri == null) {
            api.createPost(token, caption, "post", null, selectedCategorySlug, selectedSubcategory) { result ->
                result.fold(
                    onSuccess = { uploading = false; onPublished(false) },
                    onFailure = {
                        uploading = false
                        message = it.message ?: "Your post could not be published."
                    }
                )
            }
            return
        }
        api.uploadMedia(context, uri, token) { uploadResult ->
            uploadResult.fold(
                onSuccess = { uploaded ->
                    val isVideo = uploaded.contentType.startsWith("video/")
                    fun createUploadPost(thumbnailUrl: String?) {
                        if (isVideo) {
                            api.createPost(
                                token = token,
                                text = caption,
                                type = "video",
                                mediaUrl = uploaded.mediaUrl,
                                category = selectedCategorySlug,
                                subcategory = selectedSubcategory,
                                title = title.trim(),
                                thumbnailUrl = thumbnailUrl,
                                tags = tags,
                                visibility = visibility
                            ) { postResult -> finishPost(postResult, true) }
                        } else {
                            api.createPost(
                                token,
                                caption,
                                "post",
                                uploaded.mediaUrl,
                                selectedCategorySlug,
                                selectedSubcategory
                            ) { postResult -> finishPost(postResult, false) }
                        }
                    }
                    val thumbUri = thumbnail
                    if (isVideo && thumbUri != null) {
                        api.uploadMedia(context, thumbUri, token) { thumbResult ->
                            thumbResult.fold(
                                onSuccess = { createUploadPost(it.mediaUrl) },
                                onFailure = {
                                    uploading = false
                                    message = it.message ?: "Thumbnail upload failed."
                                }
                            )
                        }
                    } else {
                        createUploadPost(null)
                    }
                },
                onFailure = {
                    uploading = false
                    message = it.message ?: "Media upload failed."
                }
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZyvoBackground)
            .verticalScroll(rememberScrollState())
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Create on Zyvo", color = ZyvoTextPrimary, fontWeight = FontWeight.Bold, fontSize = 21.sp)

        if (flow == null) {
            Text("Choose how you want to publish.", color = ZyvoMuted, fontSize = 13.sp)
            FlowOptionCard(
                title = "Upload Original Video",
                subtitle = "Pick a video from your gallery. Photos and text posts also work here."
            ) { flow = FLOW_UPLOAD }
            FlowOptionCard(
                title = "Add External Video",
                subtitle = "Paste a YouTube link and publish it on Zyvo with your own thumbnail and details."
            ) { flow = FLOW_EXTERNAL }
            return@Column
        }

        OutlinedButton(
            onClick = { flow = null; message = null },
            enabled = !uploading
        ) { Text("Back to options") }

        Text(
            if (flow == FLOW_EXTERNAL) "Add External Video" else "Upload Original Video",
            color = ZyvoTextPrimary,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp
        )

        if (flow == FLOW_EXTERNAL) {
            OutlinedTextField(
                value = externalUrl,
                onValueChange = { externalUrl = it.take(2048) },
                label = { Text("YouTube video link") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = zyvoFieldColors()
            )
            val platform = if (externalUrl.isBlank()) null else detectPlatform(externalUrl)
            Text(
                when {
                    externalUrl.isBlank() -> "Supported: YouTube links (youtube.com/watch, youtu.be, shorts)."
                    platform == null -> "This link is not supported yet. Only YouTube links are available."
                    else -> "Detected platform: $platform"
                },
                color = if (platform == null && externalUrl.isNotBlank()) Color(0xFFFF7C8B) else ZyvoBlue,
                fontSize = 12.sp
            )
        } else {
            Button(
                onClick = {
                    mediaPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                    )
                },
                enabled = !uploading,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = ZyvoPanelLight),
                contentPadding = PaddingValues(13.dp)
            ) {
                Text(if (selectedMedia == null) "Choose a photo or video (optional)" else "Choose different media")
            }
            selectedMedia?.let {
                Text(
                    if (selectedIsVideo) "Video selected." else "Photo selected.",
                    color = ZyvoBlue,
                    fontSize = 12.sp
                )
            }
        }

        OutlinedTextField(
            value = caption,
            onValueChange = { caption = it.take(5000) },
            label = { Text(if (flow == FLOW_EXTERNAL || selectedIsVideo) "Description" else "Write a caption") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
            colors = zyvoFieldColors()
        )

        val showVideoDetails = flow == FLOW_EXTERNAL || selectedIsVideo
        if (showVideoDetails) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(120) },
                label = { Text("Title (3-120 characters)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = zyvoFieldColors()
            )
            OutlinedTextField(
                value = tagsText,
                onValueChange = { tagsText = it.take(300) },
                label = { Text("Tags (comma separated, up to 10)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = zyvoFieldColors()
            )

            Text("Custom thumbnail", color = ZyvoTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(
                "Use an image that shows what the video is really about. Misleading thumbnails are not allowed.",
                color = ZyvoMuted,
                fontSize = 12.sp
            )
            thumbnail?.let { ThumbnailPreview(context, it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        thumbnailPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    enabled = !uploading
                ) { Text(if (thumbnail == null) "Choose thumbnail" else "Change thumbnail") }
                if (thumbnail != null) {
                    OutlinedButton(onClick = { thumbnail = null }, enabled = !uploading) { Text("Remove") }
                }
            }

            Text("Visibility", color = ZyvoTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("public" to "Public", "unlisted" to "Unlisted", "private" to "Private").forEach { (value, label) ->
                    Button(
                        onClick = { visibility = value },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (visibility == value) ZyvoPurple else ZyvoPanelLight
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) { Text(label, fontSize = 12.sp) }
                }
            }
        }

        Text("Add to Explore", color = ZyvoTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Box {
            OutlinedButton(
                onClick = { categoryMenuExpanded = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(zyvoCategories.firstOrNull { it.slug == selectedCategorySlug }?.title ?: "Choose a category (optional)")
            }
            DropdownMenu(
                expanded = categoryMenuExpanded,
                onDismissRequest = { categoryMenuExpanded = false },
                modifier = Modifier.background(ZyvoPanel)
            ) {
                DropdownMenuItem(
                    text = { Text("No category") },
                    onClick = {
                        selectedCategorySlug = null
                        selectedSubcategory = null
                        categoryMenuExpanded = false
                    }
                )
                zyvoCategories.forEach { category ->
                    DropdownMenuItem(
                        text = { Text(category.title) },
                        onClick = {
                            selectedCategorySlug = category.slug
                            selectedSubcategory = null
                            categoryMenuExpanded = false
                        }
                    )
                }
            }
        }
        val selectedCategory = zyvoCategories.firstOrNull { it.slug == selectedCategorySlug }
        if (selectedCategory != null) {
            Box {
                OutlinedButton(
                    onClick = { subcategoryMenuExpanded = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(selectedSubcategory?.let { selectedCategory.subcategoryTitle(it) } ?: "Choose a subcategory (optional)")
                }
                DropdownMenu(
                    expanded = subcategoryMenuExpanded,
                    onDismissRequest = { subcategoryMenuExpanded = false },
                    modifier = Modifier.background(ZyvoPanel)
                ) {
                    DropdownMenuItem(
                        text = { Text("All ${selectedCategory.title}") },
                        onClick = {
                            selectedSubcategory = null
                            subcategoryMenuExpanded = false
                        }
                    )
                    selectedCategory.subcategories.forEach { subcategory ->
                        DropdownMenuItem(
                            text = { Text(selectedCategory.subcategoryTitle(subcategory)) },
                            onClick = {
                                selectedSubcategory = subcategory
                                subcategoryMenuExpanded = false
                            }
                        )
                    }
                }
            }
        }

        if (showVideoDetails) {
            PreviewCard(
                isExternal = flow == FLOW_EXTERNAL,
                context = context,
                thumbnail = thumbnail,
                title = title.trim(),
                description = caption.trim(),
                tags = tags,
                visibility = visibility
            )
        }

        message?.let { Text(it, color = Color(0xFFFF7C8B), fontSize = 13.sp) }

        Button(
            onClick = {
                uploading = true
                message = null
                if (flow == FLOW_EXTERNAL) publishExternal() else publishUpload()
            },
            enabled = canPublish,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = ZyvoPurple),
            contentPadding = PaddingValues(14.dp)
        ) {
            Text(
                when {
                    uploading -> "Publishing..."
                    showVideoDetails -> "Publish video"
                    else -> "Publish"
                }
            )
        }
    }
}

@Composable
private fun FlowOptionCard(title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        color = ZyvoPanel,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(title, color = ZyvoTextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(subtitle, color = ZyvoMuted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun ThumbnailPreview(context: Context, uri: Uri) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, uri) {
        value = withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
        }
    }
    bitmap?.let {
        Image(
            bitmap = it,
            contentDescription = "Thumbnail preview",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
        )
    }
}

@Composable
private fun PreviewCard(
    isExternal: Boolean,
    context: Context,
    thumbnail: Uri?,
    title: String,
    description: String,
    tags: List<String>,
    visibility: String
) {
    Surface(color = ZyvoPanel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Preview", color = ZyvoMuted, fontSize = 12.sp)
            if (thumbnail != null) {
                ThumbnailPreview(context, thumbnail)
            } else {
                Text(
                    if (isExternal) "No custom thumbnail. Zyvo will show the video's default thumbnail."
                    else "No custom thumbnail selected.",
                    color = ZyvoMuted,
                    fontSize = 12.sp
                )
            }
            Text(title.ifBlank { "Untitled video" }, color = ZyvoTextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            if (isExternal) {
                Text("External Video", color = ZyvoBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            if (description.isNotBlank()) {
                Text(description, color = ZyvoTextPrimary, fontSize = 13.sp)
            }
            if (tags.isNotEmpty()) {
                Text(tags.joinToString(" ") { "#$it" }, color = ZyvoBlue, fontSize = 12.sp)
            }
            Text("Visibility: ${visibility.replaceFirstChar { it.uppercase() }}", color = ZyvoMuted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun zyvoFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = ZyvoTextPrimary,
    unfocusedTextColor = ZyvoTextPrimary,
    focusedBorderColor = ZyvoPurple,
    unfocusedBorderColor = ZyvoPanelLight,
    focusedLabelColor = ZyvoBlue,
    unfocusedLabelColor = ZyvoMuted,
    cursorColor = ZyvoBlue
)

private fun isVideoSelection(context: Context, uri: Uri): Boolean =
    context.contentResolver.getType(uri)?.startsWith("video/") == true

private fun parseTagInput(raw: String): List<String> =
    raw.split(',', ' ', '\n')
        .map { it.trim().trimStart('#').lowercase() }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(10)

// Client-side hint only. The backend performs the authoritative URL validation.
private fun detectPlatform(raw: String): String? {
    val host = runCatching { java.net.URI(raw.trim()).host?.lowercase() }.getOrNull() ?: return null
    return if (host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com")) "YouTube" else null
}