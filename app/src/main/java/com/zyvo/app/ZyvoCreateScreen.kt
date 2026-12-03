package com.zyvo.app

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun ZyvoCreateScreen(
    context: Context,
    api: ZyvoApiClient,
    token: String,
    onPublished: (isVideo: Boolean) -> Unit
) {
    var selectedMedia by remember { mutableStateOf<Uri?>(null) }
    var caption by remember { mutableStateOf("") }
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

    Column(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Create on Zyvo", color = ZyvoTextPrimary, fontWeight = FontWeight.Bold, fontSize = 21.sp)
        Text("Share a post or upload a photo/video to the community.", color = ZyvoMuted, fontSize = 13.sp)
        OutlinedTextField(
            value = caption,
            onValueChange = { caption = it.take(5000) },
            label = { Text("Write a caption") },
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
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
        }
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
            Text(if (selectedMedia == null) "Choose a photo or video" else "Choose different media")
        }
        selectedMedia?.let {
            Surface(color = ZyvoPanel, shape = RoundedCornerShape(12.dp)) {
                Text(
                    "Selected media is ready to upload.",
                    color = ZyvoBlue,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
        message?.let { Text(it, color = Color(0xFFFF7C8B), fontSize = 13.sp) }
        Button(
            onClick = {
                uploading = true
                message = null
                val uri = selectedMedia
                if (uri == null) {
                    api.createPost(
                        token,
                        caption,
                        "post",
                        null,
                        selectedCategorySlug,
                        selectedSubcategory
                    ) { result ->
                        result.fold(
                            onSuccess = { uploading = false; onPublished(false) },
                            onFailure = {
                                uploading = false
                                message = it.message ?: "Your post could not be published."
                            }
                        )
                    }
                } else {
                    api.uploadMedia(context, uri, token) { uploadResult ->
                        uploadResult.fold(
                            onSuccess = { uploaded ->
                                val isVideo = uploaded.contentType.startsWith("video/")
                                val type = if (isVideo) "video" else "post"
                                api.createPost(
                                    token,
                                    caption,
                                    type,
                                    uploaded.mediaUrl,
                                    selectedCategorySlug,
                                    selectedSubcategory
                                ) { postResult ->
                                    postResult.fold(
                                        onSuccess = {
                                            uploading = false
                                            onPublished(isVideo)
                                        },
                                        onFailure = {
                                            uploading = false
                                            message = it.message ?: "Media uploaded, but the post could not be published."
                                        }
                                    )
                                }
                            },
                            onFailure = {
                                uploading = false
                                message = it.message ?: "Media upload failed."
                            }
                        )
                    }
                }
            },
            enabled = !uploading && (caption.isNotBlank() || selectedMedia != null),
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = ZyvoPurple),
            contentPadding = PaddingValues(14.dp)
        ) {
            Text(if (uploading) "Uploading and publishing..." else "Publish")
        }
    }
}
