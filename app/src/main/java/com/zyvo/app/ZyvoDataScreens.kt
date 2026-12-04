package com.zyvo.app

import android.content.Intent
import android.net.Uri
import android.media.MediaPlayer
import android.widget.MediaController
import android.widget.VideoView
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.math.BigDecimal
import kotlinx.coroutines.delay

@Composable
internal fun ZyvoFeedScreen(
    api: ZyvoApiClient,
    token: String,
    contentType: String?,
    allowTextPosts: Boolean,
    modifier: Modifier = Modifier,
    reloadKey: Int = 0,
    category: String? = null,
    subcategory: String? = null,
    searchQuery: String? = null,
    sort: String = "latest",
    source: String? = null
) {
    var posts by remember { mutableStateOf(emptyList<ZyvoPost>()) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf("") }
    var commentPost by remember { mutableStateOf<ZyvoPost?>(null) }
    var comments by remember { mutableStateOf(emptyList<ZyvoComment>()) }
    var commentDraft by remember { mutableStateOf("") }
    var commentsLoading by remember { mutableStateOf(false) }
    var commentError by remember { mutableStateOf<String?>(null) }
    var commentSaving by remember { mutableStateOf(false) }
    var requestGeneration by remember { mutableIntStateOf(0) }
    val context = LocalContext.current

    fun refresh() {
        val requestId = ++requestGeneration
        loading = true
        error = null
        api.feed(token, contentType, category, subcategory, searchQuery, sort, source) { result ->
            if (requestId == requestGeneration) {
                result.fold(
                    onSuccess = {
                        posts = it
                        loading = false
                    },
                    onFailure = {
                        error = it.message ?: "Could not load the feed."
                        loading = false
                    }
                )
            }
        }
    }

    LaunchedEffect(token, contentType, category, subcategory, searchQuery, sort, source, reloadKey) {
        if (!searchQuery.isNullOrBlank()) delay(300)
        refresh()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (allowTextPosts) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZyvoField(
                        value = draft,
                        onValueChange = { draft = it.take(5000) },
                        label = "Share something with ZyvoVibe",
                        minLines = 2
                    )
                    Button(
                        onClick = {
                            busy = true
                            error = null
                            api.createPost(token, draft, "post", null) { result ->
                                result.fold(
                                    onSuccess = {
                                        draft = ""
                                        busy = false
                                        refresh()
                                    },
                                    onFailure = {
                                        error = it.message ?: "Your post could not be published."
                                        busy = false
                                    }
                                )
                            }
                        },
                        enabled = !busy && draft.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = ZyvoPurple)
                    ) {
                        if (busy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        else Text("Publish post")
                    }
                }
            }
        }

        if (loading) {
            items(3) { ZyvoFeedLoadingSkeleton() }
        }
        if (error != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(error.orEmpty(), color = Color(0xFFFF7C8B), fontSize = 13.sp)
                    Button(onClick = ::refresh) { Text("Retry") }
                }
            }
        }
        if (!loading && error == null && posts.isEmpty()) {
            item {
                ZyvoMessageCard(
                    title = when {
                        !searchQuery.isNullOrBlank() -> "No matching Zyvo posts"
                        category != null -> "No ${findZyvoCategory(category)?.title ?: "category"} posts yet"
                        contentType == "video" -> "No videos yet"
                        else -> "Your feed is ready"
                    },
                    detail = when {
                        !searchQuery.isNullOrBlank() -> "Try another search or clear the filters to see more."
                        category != null -> "Be the first creator to share something in this category."
                        contentType == "video" -> "Videos uploaded by Zyvo creators will appear here."
                        else -> "Be the first to share a post with the community."
                    }
                )
            }
        }
        items(posts, key = { it.id }) { post ->
            ZyvoPostCard(
                post = post,
                api = api,
                token = token,
                onLike = {
                    api.setLiked(token, post.id, !post.likedByMe) { result ->
                        result.fold(
                            onSuccess = { updated ->
                                posts = posts.map { if (it.id == updated.id) updated else it }
                            },
                            onFailure = { error = it.message ?: "Like could not be saved." }
                        )
                    }
                },
                onComments = {
                    commentPost = post
                    commentDraft = ""
                    commentError = null
                    commentsLoading = true
                    api.comments(token, post.id) { result ->
                        result.fold(
                            onSuccess = { comments = it; commentsLoading = false },
                            onFailure = {
                                commentError = it.message ?: "Comments could not be loaded."
                                commentsLoading = false
                            }
                        )
                    }
                },
                onSave = {
                    api.setSaved(token, post.id, !post.savedByMe) { result ->
                        result.fold(
                            onSuccess = {
                                posts = posts.map { item ->
                                    if (item.id == post.id) item.copy(savedByMe = !post.savedByMe) else item
                                }
                            },
                            onFailure = { error = it.message ?: "Post could not be saved." }
                        )
                    }
                },
                onShare = { sharePost(context, post) },
                onDelete = if (post.ownedByMe) {
                    {
                        api.deletePost(token, post.id) { result ->
                            result.fold(
                                onSuccess = { cleanupPending ->
                                    posts = posts.filterNot { it.id == post.id }
                                    if (cleanupPending) error = "Post deleted, but its media file needs cleanup."
                                },
                                onFailure = { error = it.message ?: "Your post could not be deleted." }
                            )
                        }
                    }
                } else null,
                onVideoStarted = {
                    if (post.contentType == "video") {
                        api.recordVideoWatch(token, post.id) { result ->
                            result.onFailure { error = it.message ?: "Watch history could not be saved." }
                        }
                    }
                }
            )
        }
    }

    commentPost?.let { post ->
        AlertDialog(
            onDismissRequest = { if (!commentSaving) commentPost = null },
            title = { Text("Comments") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (commentsLoading) {
                            CircularProgressIndicator(color = ZyvoBlue, modifier = Modifier.size(24.dp))
                        } else if (comments.isEmpty() && commentError == null) {
                            Text("No comments yet.", color = ZyvoMuted, fontSize = 13.sp)
                        }
                        comments.forEach { comment ->
                            Column {
                                Text(comment.author.displayName, color = ZyvoBlue, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text(comment.body, color = ZyvoTextPrimary, fontSize = 13.sp)
                            }
                        }
                    }
                    commentError?.let { Text(it, color = Color(0xFFFF7C8B), fontSize = 12.sp) }
                    ZyvoField(commentDraft, { commentDraft = it.take(2000) }, "Add a comment")
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !commentSaving && commentDraft.isNotBlank(),
                    onClick = {
                        commentSaving = true
                        api.addComment(token, post.id, commentDraft) { result ->
                            result.fold(
                                onSuccess = {
                                    commentDraft = ""
                                    api.comments(token, post.id) { refreshed ->
                                        refreshed.fold(
                                            onSuccess = { comments = it; commentError = null },
                                            onFailure = { commentError = it.message ?: "Comments could not be refreshed." }
                                        )
                                        commentSaving = false
                                    }
                                    refresh()
                                },
                                onFailure = {
                                    commentError = it.message ?: "Comment could not be posted."
                                    commentSaving = false
                                }
                            )
                        }
                    }
                ) { Text(if (commentSaving) "Posting..." else "Post") }
            },
            dismissButton = {
                TextButton(onClick = { if (!commentSaving) commentPost = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun ZyvoFeedLoadingSkeleton() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = ZyvoPanel,
        shape = RoundedCornerShape(18.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, ZyvoBorder)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(ZyvoPanelLight))
                Spacer(Modifier.width(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.fillMaxWidth(0.42f).height(11.dp).clip(RoundedCornerShape(6.dp)).background(ZyvoPanelLight))
                    Box(Modifier.fillMaxWidth(0.25f).height(8.dp).clip(RoundedCornerShape(6.dp)).background(ZyvoPanelLight))
                }
            }
            Box(Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(12.dp)).background(ZyvoPanelLight))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.width(46.dp).height(9.dp).clip(RoundedCornerShape(6.dp)).background(ZyvoPanelLight))
                Box(Modifier.width(62.dp).height(9.dp).clip(RoundedCornerShape(6.dp)).background(ZyvoPanelLight))
                Spacer(Modifier.weight(1f))
                Box(Modifier.width(32.dp).height(9.dp).clip(RoundedCornerShape(6.dp)).background(ZyvoPanelLight))
            }
        }
    }
}

@Composable
internal fun ZyvoSavedPostsScreen(api: ZyvoApiClient, token: String) {
    var posts by remember { mutableStateOf(emptyList<ZyvoPost>()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    fun refresh() {
        loading = true
        error = null
        api.savedPosts(token) { result ->
            result.fold(
                onSuccess = { posts = it; loading = false },
                onFailure = { error = it.message ?: "Saved posts could not be loaded."; loading = false }
            )
        }
    }

    LaunchedEffect(token) { refresh() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Saved posts", color = ZyvoTextPrimary, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        }
        if (loading) item { CircularProgressIndicator(color = ZyvoBlue) }
        if (error != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(error.orEmpty(), color = Color(0xFFFF7C8B), fontSize = 13.sp)
                    Button(onClick = ::refresh) { Text("Retry") }
                }
            }
        }
        if (!loading && error == null && posts.isEmpty()) {
            item {
                ZyvoMessageCard(
                    title = "Your saved posts appear here",
                    detail = "Use the bookmark button on a post to keep it in your library."
                )
            }
        }
        items(posts, key = { it.id }) { post ->
            ZyvoPostCard(
                post = post,
                api = api,
                token = token,
                onLike = {
                    api.setLiked(token, post.id, !post.likedByMe) { result ->
                        result.onSuccess { updated -> posts = posts.map { if (it.id == updated.id) updated else it } }
                            .onFailure { error = it.message ?: "Like could not be saved." }
                    }
                },
                onComments = null,
                onSave = {
                    api.setSaved(token, post.id, false) { result ->
                        result.fold(
                            onSuccess = { posts = posts.filterNot { it.id == post.id } },
                            onFailure = { error = it.message ?: "Post could not be removed from your library." }
                        )
                    }
                },
                onShare = { sharePost(context, post) },
                onDelete = if (post.ownedByMe) {
                    {
                        api.deletePost(token, post.id) { result ->
                            result.fold(
                                onSuccess = { cleanupPending ->
                                    posts = posts.filterNot { it.id == post.id }
                                    if (cleanupPending) error = "Post deleted, but its media file needs cleanup."
                                },
                                onFailure = { error = it.message ?: "Your post could not be deleted." }
                            )
                        }
                    }
                } else null
            )
        }
    }
}

@Composable
internal fun ZyvoNotificationsScreen(api: ZyvoApiClient, token: String) {
    var notifications by remember { mutableStateOf(emptyList<ZyvoNotification>()) }
    var loading by remember { mutableStateOf(true) }
    var markingRead by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        loading = true
        error = null
        api.notifications(token) { result ->
            result.fold(
                onSuccess = { notifications = it; loading = false },
                onFailure = { error = it.message ?: "Notifications could not be loaded."; loading = false }
            )
        }
    }

    LaunchedEffect(token) { refresh() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Notifications", color = ZyvoTextPrimary, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.weight(1f))
                TextButton(
                    enabled = !markingRead && notifications.any { it.readAt == null },
                    onClick = {
                        markingRead = true
                        api.markNotificationsRead(token) { result ->
                            result.fold(
                                onSuccess = { notifications = notifications.map { it.copy(readAt = "read") }; markingRead = false },
                                onFailure = { error = it.message ?: "Notifications could not be marked as read."; markingRead = false }
                            )
                        }
                    }
                ) { Text(if (markingRead) "Saving..." else "Mark all read") }
            }
        }
        if (loading) item { CircularProgressIndicator(color = ZyvoBlue) }
        if (error != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(error.orEmpty(), color = Color(0xFFFF7C8B), fontSize = 13.sp)
                    Button(onClick = ::refresh) { Text("Retry") }
                }
            }
        }
        if (!loading && error == null && notifications.isEmpty()) {
            item { ZyvoMessageCard("No notifications yet", "Likes, comments and new followers will show up here.") }
        }
        items(notifications, key = { it.id }) { notification ->
            Surface(color = ZyvoPanel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val action = when (notification.type) {
                        "like" -> "liked your post"
                        "comment" -> "commented on your post"
                        "follow" -> "started following you"
                        else -> "interacted with you"
                    }
                    Text("${notification.actor.displayName} $action", color = ZyvoTextPrimary, fontSize = 14.sp)
                    Text(if (notification.readAt == null) "New" else "Read", color = if (notification.readAt == null) ZyvoBlue else ZyvoMuted, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
internal fun ZyvoPostCard(
    post: ZyvoPost,
    api: ZyvoApiClient,
    token: String,
    onLike: () -> Unit,
    onComments: (() -> Unit)?,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onVideoStarted: () -> Unit = {}
) {
    var confirmDelete by remember(post.id) { mutableStateOf(false) }
    var followingCreator by remember(post.id) { mutableStateOf(post.followingCreator) }
    var followError by remember(post.id) { mutableStateOf<String?>(null) }
    Surface(color = ZyvoPanel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(post.author.displayName, color = ZyvoTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("@${post.author.username}", color = ZyvoMuted, fontSize = 11.sp)
                }
                if (!post.ownedByMe && post.contentType in setOf("video", "audio")) {
                    TextButton(onClick = {
                        followError = null
                        api.setFollowing(token, post.author.id, !followingCreator) { result ->
                            result.fold(
                                onSuccess = { followingCreator = it },
                                onFailure = { followError = it.message ?: "Creator subscription could not be updated." }
                            )
                        }
                    }) { Text(if (followingCreator) "Subscribed" else "Subscribe") }
                }
            }
            followError?.let { Text(it, color = Color(0xFFD7465F), fontSize = 11.sp) }
            post.category?.let { slug ->
                val category = findZyvoCategory(slug)
                val label = listOfNotNull(
                    category?.title ?: slug,
                    post.subcategory?.let { category?.subcategoryTitle(it) ?: it }
                ).joinToString(" · ")
                Surface(color = ZyvoPanelLight, shape = RoundedCornerShape(20.dp)) {
                    Text(
                        label,
                        color = ZyvoTextPrimary,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
            if (post.title.isNotBlank()) {
                Text(post.title, color = ZyvoTextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            if (post.sourceType == "external") {
                Surface(color = ZyvoBlue.copy(alpha = 0.18f), shape = RoundedCornerShape(20.dp)) {
                    Text(
                        "External Video · YouTube",
                        color = ZyvoBlue,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
            if (post.contentType == "video") {
                Text(
                    "${post.viewCount} views · ${post.createdAt.take(10)}",
                    color = ZyvoMuted,
                    fontSize = 11.sp
                )
            }
            if (post.body.isNotBlank()) {
                Text(post.body, color = ZyvoTextPrimary, fontSize = 14.sp, lineHeight = 20.sp)
            }
            ZyvoPostMedia(post, onVideoStarted)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onLike) {
                    Icon(
                        imageVector = if (post.likedByMe) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = if (post.likedByMe) "Unlike" else "Like",
                        tint = if (post.likedByMe) ZyvoPink else ZyvoMuted
                    )
                }
                Text("${post.likeCount}", color = ZyvoMuted, fontSize = 12.sp)
                Spacer(Modifier.size(18.dp))
                if (onComments != null) {
                    Text(
                        "${post.commentCount} comments",
                        color = ZyvoMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.clickable(onClick = onComments)
                    )
                } else {
                    Text("${post.commentCount} comments", color = ZyvoMuted, fontSize = 12.sp)
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onSave) {
                    Icon(
                        if (post.savedByMe) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = if (post.savedByMe) "Remove saved post" else "Save post",
                        tint = if (post.savedByMe) ZyvoBlue else ZyvoMuted
                    )
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Filled.Share, contentDescription = "Share post", tint = ZyvoMuted)
                }
                if (onDelete != null) {
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete your upload", tint = Color(0xFFD7465F))
                    }
                }
                Text(post.contentType.replaceFirstChar { it.uppercase() }, color = ZyvoBlue, fontSize = 11.sp)
            }
        }
    }
    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this upload?") },
            text = { Text("This removes your post and its uploaded media when it is not used elsewhere.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text("Delete", color = Color(0xFFD7465F)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ZyvoPostMedia(post: ZyvoPost, onVideoStarted: () -> Unit) {
    val mediaUrl = post.mediaUrl
    when {
        post.contentType == "video" && post.sourceType == "external" && !post.externalVideoId.isNullOrBlank() ->
            ExternalVideoBlock(post, onVideoStarted)
        post.contentType == "video" && mediaUrl != null ->
            UploadedVideoBlock(mediaUrl, post.thumbnailUrl, onVideoStarted)
        post.contentType == "audio" && mediaUrl != null -> ZyvoAudioPlayer(mediaUrl)
        mediaUrl != null -> ZyvoImagePreview(mediaUrl, "Photo attached to ${post.author.displayName}'s post")
    }
}

@Composable
private fun ExternalVideoBlock(post: ZyvoPost, onVideoStarted: () -> Unit) {
    val context = LocalContext.current
    val videoId = post.externalVideoId.orEmpty()
    var playing by remember(post.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (playing) {
            YouTubeEmbedPlayer(videoId = videoId, onStarted = onVideoStarted)
        } else {
            VideoThumbnail(
                thumbnailUrl = post.thumbnailUrl ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                description = "Thumbnail for ${post.title.ifBlank { "this video" }}",
                onPlay = { playing = true }
            )
        }
        TextButton(onClick = { openUrl(context, post.externalUrl) }) {
            Text("Open on YouTube", color = ZyvoBlue, fontSize = 12.sp)
        }
    }
}

@Composable
private fun UploadedVideoBlock(mediaUrl: String, thumbnailUrl: String?, onVideoStarted: () -> Unit) {
    var playing by remember(mediaUrl) { mutableStateOf(false) }
    if (thumbnailUrl == null || playing) {
        ZyvoVideo(mediaUrl, onVideoStarted)
    } else {
        VideoThumbnail(thumbnailUrl = thumbnailUrl, description = "Video thumbnail", onPlay = { playing = true })
    }
}

@Composable
private fun VideoThumbnail(thumbnailUrl: String, description: String, onPlay: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onPlay),
        contentAlignment = Alignment.Center
    ) {
        ZyvoImagePreview(thumbnailUrl, description)
        Surface(color = Color.Black.copy(alpha = 0.55f), shape = CircleShape, modifier = Modifier.size(56.dp)) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Icon(Icons.Filled.PlayArrow, contentDescription = "Play video", tint = Color.White, modifier = Modifier.size(32.dp))
            }
        }
    }
}

// Official YouTube iframe embed. Playback, branding and controls are provided by YouTube.
@Composable
private fun YouTubeEmbedPlayer(videoId: String, onStarted: () -> Unit) {
    val startedCallback by rememberUpdatedState(onStarted)
    LaunchedEffect(videoId) { startedCallback() }
    AndroidView(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(14.dp)),
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webChromeClient = WebChromeClient()
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val host = request?.url?.host.orEmpty().lowercase()
                        if (isYouTubeHost(host)) return false
                        openUrl(context, request?.url?.toString())
                        return true
                    }
                }
                loadDataWithBaseURL("https://www.youtube.com", youTubeEmbedHtml(videoId), "text/html", "UTF-8", null)
            }
        },
        onRelease = { it.destroy() }
    )
}

private fun youTubeEmbedHtml(videoId: String): String = """
    <!DOCTYPE html>
    <html>
    <head>
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <style>html, body, iframe { margin:0; padding:0; width:100%; height:100%; border:0; background:#000; }</style>
    </head>
    <body>
    <iframe src="https://www.youtube.com/embed/$videoId?playsinline=1&rel=0"
        allow="accelerometer; autoplay; encrypted-media; gyroscope; picture-in-picture" allowfullscreen></iframe>
    </body>
    </html>
""".trimIndent()

private fun isYouTubeHost(host: String): Boolean =
    host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be" ||
        host == "youtube-nocookie.com" || host.endsWith(".youtube-nocookie.com")

private fun openUrl(context: android.content.Context, url: String?) {
    if (url.isNullOrBlank()) return
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
}

private fun sharePost(context: android.content.Context, post: ZyvoPost) {
    val mediaUrl = post.mediaUrl?.let { media ->
        if (media.startsWith("https://")) media else "${BuildConfig.ZYVO_API_BASE_URL.trimEnd('/')}$media"
    }
    val text = buildString {
        append("${post.author.displayName} on Zyvo")
        if (post.body.isNotBlank()) append("\n${post.body}")
        if (mediaUrl != null) append("\n$mediaUrl")
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "Share Zyvo post"))
}

@Composable
internal fun ZyvoVideo(mediaUrl: String, onPlaybackStarted: () -> Unit = {}) {
    val context = LocalContext.current
    val baseUrl = BuildConfig.ZYVO_API_BASE_URL.trimEnd('/')
    val absoluteUrl = if (mediaUrl.startsWith("https://")) mediaUrl else "$baseUrl$mediaUrl"
    val playbackCallback by rememberUpdatedState(onPlaybackStarted)
    var watchRecorded by remember(absoluteUrl) { mutableStateOf(false) }
    AndroidView(
        modifier = Modifier.fillMaxWidth().height(220.dp),
        factory = {
            VideoView(context).apply {
                setMediaController(MediaController(context).also { it.setAnchorView(this) })
                setOnInfoListener { _, what, _ ->
                    if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START && !watchRecorded) {
                        watchRecorded = true
                        playbackCallback()
                    }
                    false
                }
                setVideoURI(Uri.parse(absoluteUrl))
            }
        },
        update = { view ->
            val current = view.tag as? String
            if (current != absoluteUrl) {
                view.tag = absoluteUrl
                view.setVideoURI(Uri.parse(absoluteUrl))
            }
        }
    )
}

@Composable
private fun ZyvoAudioPlayer(mediaUrl: String) {
    val context = LocalContext.current
    val baseUrl = BuildConfig.ZYVO_API_BASE_URL.trimEnd('/')
    val absoluteUrl = if (mediaUrl.startsWith("https://")) mediaUrl else "$baseUrl$mediaUrl"
    val player = remember(absoluteUrl) { MediaPlayer() }
    var prepared by remember(absoluteUrl) { mutableStateOf(false) }
    var playing by remember(absoluteUrl) { mutableStateOf(false) }
    var error by remember(absoluteUrl) { mutableStateOf<String?>(null) }

    DisposableEffect(player, absoluteUrl) {
        try {
            player.setDataSource(context, Uri.parse(absoluteUrl))
            player.setOnPreparedListener {
                prepared = true
            }
            player.setOnCompletionListener {
                playing = false
            }
            player.setOnErrorListener { _, _, _ ->
                error = "This audio file could not be played."
                playing = false
                true
            }
            player.prepareAsync()
        } catch (exception: Exception) {
            error = exception.message ?: "This audio file could not be opened."
        }
        onDispose {
            player.setOnPreparedListener(null)
            player.setOnCompletionListener(null)
            player.setOnErrorListener(null)
            player.release()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Button(
            onClick = {
                if (playing) {
                    player.pause()
                    playing = false
                } else {
                    player.start()
                    playing = true
                }
            },
            enabled = prepared && error == null,
            colors = ButtonDefaults.buttonColors(containerColor = ZyvoPanelLight)
        ) { Text(if (playing) "Pause audio" else "Play audio") }
        error?.let { Text(it, color = Color(0xFFFF7C8B), fontSize = 12.sp) }
    }
}

@Composable
internal fun ZyvoEducationScreen(
    api: ZyvoApiClient,
    token: String,
    onStartPayment: (ZyvoCheckoutOrder, (Result<ZyvoMarketOrder>) -> Unit) -> Unit
) {
    var courses by remember { mutableStateOf(emptyList<ZyvoCourse>()) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("0") }
    var message by remember { mutableStateOf<String?>(null) }
    var selectedCourse by remember { mutableStateOf<ZyvoCourse?>(null) }
    var lessons by remember { mutableStateOf(emptyList<ZyvoCourseLesson>()) }
    var lessonsLoading by remember { mutableStateOf(false) }
    var lessonsError by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        loading = true
        api.courses(token) { result ->
            result.fold(
                onSuccess = { courses = it; loading = false },
                onFailure = { message = it.message ?: "Courses could not be loaded."; loading = false }
            )
        }
    }
    fun openCourse(course: ZyvoCourse) {
        selectedCourse = course
        lessonsLoading = true
        lessonsError = null
        api.courseLessons(token, course.id) { result ->
            result.fold(
                onSuccess = { lessons = it; lessonsLoading = false },
                onFailure = { lessonsError = it.message ?: "Course lessons could not be loaded."; lessonsLoading = false }
            )
        }
    }
    LaunchedEffect(token) { refresh() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Publish a course", color = ZyvoTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                ZyvoField(title, { title = it.take(160) }, "Course title", singleLine = true)
                ZyvoField(description, { description = it.take(5000) }, "What will learners study?", minLines = 3)
                ZyvoField(price, { price = it.take(10) }, "Price in ₹ (0 = free)", singleLine = true)
                Text("Premium courses start at ₹10. Payment requires a configured provider account.", color = ZyvoMuted, fontSize = 11.sp)
                Button(
                    onClick = {
                        val priceMinor = try {
                            BigDecimal(price).movePointRight(2).longValueExact()
                        } catch (_: NumberFormatException) {
                            null
                        } catch (_: ArithmeticException) {
                            null
                        }
                        if (priceMinor == null || priceMinor < 0 || (priceMinor > 0 && priceMinor < 1000)) {
                            message = "Set the price to ₹0 or at least ₹10."
                            return@Button
                        }
                        saving = true
                        message = null
                        api.createCourse(token, title, description, priceMinor) { result ->
                            result.fold(
                                onSuccess = {
                                    title = ""
                                    description = ""
                                    price = "0"
                                    saving = false
                                    message = "Course published."
                                    refresh()
                                },
                                onFailure = {
                                    saving = false
                                    message = it.message ?: "Course could not be published."
                                }
                            )
                        }
                    },
                    enabled = !saving && title.isNotBlank() && description.isNotBlank() && price.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = ZyvoPurple)
                ) { Text(if (saving) "Publishing..." else "Publish course") }
                message?.let { Text(it, color = ZyvoMuted, fontSize = 12.sp) }
            }
        }
        item { Text("Courses from Zyvo creators", color = ZyvoTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        if (loading) item { CircularProgressIndicator(color = ZyvoBlue) }
        if (!loading && courses.isEmpty()) item {
            ZyvoMessageCard("No courses yet", "Published courses will appear here.")
        }
        items(courses, key = { it.id }) { course ->
            var confirmArchive by remember(course.id) { mutableStateOf(false) }
            var archiving by remember(course.id) { mutableStateOf(false) }
            Surface(color = ZyvoPanel, shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(course.title, color = ZyvoTextPrimary, fontWeight = FontWeight.Bold)
                    Text(course.description, color = ZyvoMuted, fontSize = 13.sp)
                    Text("By ${course.creatorName}", color = ZyvoBlue, fontSize = 11.sp)
                    if (course.archived) {
                        Text("Removed from discovery · current learners keep access", color = ZyvoMuted, fontSize = 11.sp)
                    }
                    Text(
                        if (course.priceMinor == 0L) "Free" else "₹${"%.2f".format(course.priceMinor / 100.0)}",
                        color = ZyvoBlue,
                        fontWeight = FontWeight.SemiBold
                    )
                    Button(
                        onClick = {
                            if (course.enrolledByMe) {
                                openCourse(course)
                            } else if (course.priceMinor == 0L) {
                                api.enroll(token, course.id) { result ->
                                    result.fold(
                                        onSuccess = {
                                            message = "You are enrolled in ${course.title}."
                                            openCourse(course.copy(enrolledByMe = true))
                                            refresh()
                                        },
                                        onFailure = { message = it.message ?: "Enrollment failed." }
                                    )
                                }
                            } else if (course.productId == null) {
                                message = "This course has no valid payment product."
                            } else {
                                api.checkout(token, course.productId) { orderResult ->
                                    orderResult.fold(
                                        onSuccess = { order ->
                                            onStartPayment(order) { paymentResult ->
                                                paymentResult.fold(
                                                    onSuccess = { payment ->
                                                        if (payment.status == "paid") {
                                                            message = "Payment confirmed. You are enrolled in ${course.title}."
                                                            openCourse(course.copy(enrolledByMe = true))
                                                        } else {
                                                            message = "Payment is not confirmed yet. Check your order before retrying."
                                                        }
                                                        refresh()
                                                    },
                                                    onFailure = { message = it.message ?: "Course payment failed." }
                                                )
                                            }
                                        },
                                        onFailure = { message = it.message ?: "Course checkout could not start." }
                                    )
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ZyvoPanelLight)
                    ) {
                        Text(
                            when {
                                course.enrolledByMe -> "Open lessons"
                                course.priceMinor == 0L -> "Enroll free"
                                else -> "Buy course"
                            }
                        )
                    }
                    if (course.ownedByMe && !course.archived) {
                        TextButton(onClick = { confirmArchive = true }, enabled = !archiving) {
                            Text(if (archiving) "Removing..." else "Remove course")
                        }
                    }
                }
            }
            if (confirmArchive) {
                AlertDialog(
                    onDismissRequest = { if (!archiving) confirmArchive = false },
                    title = { Text("Remove this course?") },
                    text = { Text("It will leave discovery and stop new enrollments. Existing learners keep access to their lessons.") },
                    confirmButton = {
                        TextButton(
                            enabled = !archiving,
                            onClick = {
                                archiving = true
                                api.archiveCourse(token, course.id) { result ->
                                    result.fold(
                                        onSuccess = {
                                            archiving = false
                                            confirmArchive = false
                                            message = "Course removed. Existing learners keep access."
                                            refresh()
                                        },
                                        onFailure = {
                                            archiving = false
                                            message = it.message ?: "Course could not be removed."
                                        }
                                    )
                                }
                            }
                        ) { Text("Remove") }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmArchive = false }, enabled = !archiving) { Text("Cancel") }
                    }
                )
            }
        }
        selectedCourse?.let { course ->
                item {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(course.title, color = ZyvoTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "${lessons.count { it.completed }} / ${lessons.size} lessons completed",
                                color = ZyvoMuted,
                                fontSize = 12.sp
                            )
                        }
                        TextButton(onClick = { selectedCourse = null }) { Text("Close") }
                    }
                }
                if (course.ownedByMe) {
                    item {
                        ZyvoCourseLessonComposer(
                            api = api,
                            token = token,
                            course = course,
                            onCreated = { openCourse(course) }
                        )
                    }
                }
                if (lessonsLoading) item { CircularProgressIndicator(color = ZyvoBlue) }
                lessonsError?.let { errorMessage ->
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(errorMessage, color = Color(0xFFD7465F), fontSize = 12.sp)
                            Button(onClick = { openCourse(course) }) { Text("Retry lessons") }
                        }
                    }
                }
                if (!lessonsLoading && lessonsError == null && lessons.isEmpty()) {
                    item { ZyvoMessageCard("No lessons published", "The course creator has not added lessons yet.") }
                }
                items(lessons, key = { "lesson-${it.id}" }) { lesson ->
                    ZyvoCourseLessonCard(
                        api = api,
                        token = token,
                        lesson = lesson,
                        canDelete = course.ownedByMe,
                        onUpdated = { openCourse(course) }
                    )
                }
        }
    }
}

@Composable
private fun ZyvoCourseLessonComposer(
    api: ZyvoApiClient,
    token: String,
    course: ZyvoCourse,
    onCreated: () -> Unit
) {
    var title by remember(course.id) { mutableStateOf("") }
    var content by remember(course.id) { mutableStateOf("") }
    var example by remember(course.id) { mutableStateOf("") }
    var exercise by remember(course.id) { mutableStateOf("") }
    var question by remember(course.id) { mutableStateOf("") }
    var optionOne by remember(course.id) { mutableStateOf("") }
    var optionTwo by remember(course.id) { mutableStateOf("") }
    var optionThree by remember(course.id) { mutableStateOf("") }
    var optionFour by remember(course.id) { mutableStateOf("") }
    var correctOption by remember(course.id) { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Surface(color = ZyvoPanel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Add an original lesson", color = ZyvoTextPrimary, fontWeight = FontWeight.Bold)
            ZyvoField(title, { title = it.take(160) }, "Lesson title", singleLine = true)
            ZyvoField(content, { content = it.take(20000) }, "Detailed explanation", minLines = 4)
            ZyvoField(example, { example = it.take(10000) }, "Worked example (optional)", minLines = 2)
            ZyvoField(exercise, { exercise = it.take(4000) }, "Practice exercise (optional)", minLines = 2)
            ZyvoField(question, { question = it.take(600) }, "Quiz question (optional)", minLines = 2)
            if (question.isNotBlank()) {
                val options = listOf(optionOne, optionTwo, optionThree, optionFour)
                options.forEachIndexed { index, value ->
                    ZyvoField(
                        value,
                        { updated ->
                            when (index) {
                                0 -> optionOne = updated.take(300)
                                1 -> optionTwo = updated.take(300)
                                2 -> optionThree = updated.take(300)
                                else -> optionFour = updated.take(300)
                            }
                        },
                        "Answer ${index + 1}",
                        singleLine = true
                    )
                }
                Text("Choose the correct answer", color = ZyvoMuted, fontSize = 12.sp)
                options.indices.forEach { index ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = correctOption == index, onClick = { correctOption = index })
                        Text("Answer ${index + 1}", color = ZyvoTextPrimary, fontSize = 12.sp)
                    }
                }
            }
            error?.let { Text(it, color = Color(0xFFD7465F), fontSize = 12.sp) }
            Button(
                onClick = {
                    if (question.isNotBlank() && listOf(optionOne, optionTwo, optionThree, optionFour).any { it.isBlank() }) {
                        error = "Fill all four quiz answers or remove the quiz question."
                        return@Button
                    }
                    saving = true
                    error = null
                    val options = if (question.isBlank()) emptyList() else listOf(optionOne, optionTwo, optionThree, optionFour)
                    api.createCourseLesson(
                        token = token,
                        courseId = course.id,
                        title = title,
                        content = content,
                        example = example,
                        exercise = exercise,
                        quizQuestion = question,
                        quizOptions = options,
                        correctOption = correctOption
                    ) { result ->
                        result.fold(
                            onSuccess = {
                                title = ""
                                content = ""
                                example = ""
                                exercise = ""
                                question = ""
                                optionOne = ""
                                optionTwo = ""
                                optionThree = ""
                                optionFour = ""
                                saving = false
                                onCreated()
                            },
                            onFailure = {
                                saving = false
                                error = it.message ?: "Lesson could not be published."
                            }
                        )
                    }
                },
                enabled = !saving && title.isNotBlank() && content.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = ZyvoPurple)
            ) { Text(if (saving) "Publishing lesson..." else "Publish lesson") }
        }
    }
}

@Composable
private fun ZyvoCourseLessonCard(
    api: ZyvoApiClient,
    token: String,
    lesson: ZyvoCourseLesson,
    canDelete: Boolean,
    onUpdated: () -> Unit
) {
    var answers by remember(lesson.id) { mutableStateOf(emptyMap<String, Int>()) }
    var submitting by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember(lesson.id) { mutableStateOf(false) }
    var deleting by remember(lesson.id) { mutableStateOf(false) }

    Surface(color = ZyvoPanel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${lesson.position + 1}. ${lesson.title}", color = ZyvoTextPrimary, fontWeight = FontWeight.Bold)
            Text(lesson.content, color = ZyvoTextPrimary, fontSize = 13.sp, lineHeight = 19.sp)
            if (lesson.example.isNotBlank()) {
                Text("Example", color = ZyvoBlue, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                Text(lesson.example, color = ZyvoMuted, fontSize = 12.sp)
            }
            if (lesson.exercise.isNotBlank()) {
                Text("Practice", color = ZyvoBlue, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                Text(lesson.exercise, color = ZyvoMuted, fontSize = 12.sp)
            }
            lesson.questions.forEach { question ->
                Text(question.question, color = ZyvoTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                question.options.forEachIndexed { index, option ->
                    Row(
                        Modifier.fillMaxWidth().clickable { answers = answers + (question.id to index) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = answers[question.id] == index,
                            onClick = { answers = answers + (question.id to index) }
                        )
                        Text(option, color = ZyvoTextPrimary, fontSize = 12.sp)
                    }
                }
                question.explanation?.let { Text(it, color = ZyvoBlue, fontSize = 11.sp) }
            }
            if (lesson.completed) {
                Text(
                    "Completed · ${lesson.scorePercent ?: 100}%",
                    color = ZyvoBlue,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
            }
            feedback?.let { Text(it, color = ZyvoMuted, fontSize = 12.sp) }
            if (canDelete) {
                TextButton(onClick = { confirmDelete = true }, enabled = !deleting) {
                    Text(if (deleting) "Deleting..." else "Delete lesson")
                }
            }
            Button(
                onClick = {
                    submitting = true
                    feedback = null
                    api.submitLessonProgress(token, lesson.id, answers) { result ->
                        result.fold(
                            onSuccess = {
                                submitting = false
                                feedback = if (it.passed) "Quiz passed: ${it.scorePercent}%." else "Score ${it.scorePercent}%. You need 70% to complete this lesson."
                                if (it.completed) onUpdated()
                            },
                            onFailure = {
                                submitting = false
                                feedback = it.message ?: "Lesson progress could not be saved."
                            }
                        )
                    }
                },
                enabled = !submitting && !lesson.completed && answers.size == lesson.questions.size,
                colors = ButtonDefaults.buttonColors(containerColor = ZyvoPanelLight)
            ) {
                Text(
                    when {
                        submitting -> "Saving..."
                        lesson.completed -> "Completed"
                        lesson.questions.isEmpty() -> "Mark complete"
                        else -> "Submit quiz"
                    }
                )
            }
        }
        if (confirmDelete) {
            AlertDialog(
                onDismissRequest = { if (!deleting) confirmDelete = false },
                title = { Text("Delete this lesson?") },
                text = { Text("Learners will no longer be able to access this lesson.") },
                confirmButton = {
                    TextButton(
                        enabled = !deleting,
                        onClick = {
                            deleting = true
                            api.deleteCourseLesson(token, lesson.id) { result ->
                                result.fold(
                                    onSuccess = {
                                        deleting = false
                                        confirmDelete = false
                                        onUpdated()
                                    },
                                    onFailure = {
                                        deleting = false
                                        feedback = it.message ?: "Lesson could not be deleted."
                                        confirmDelete = false
                                    }
                                )
                            }
                        }
                    ) { Text("Delete") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDelete = false }, enabled = !deleting) { Text("Cancel") }
                }
            )
        }
    }
}

@Composable
internal fun ZyvoJobsScreen(api: ZyvoApiClient, token: String) {
    var jobs by remember { mutableStateOf(emptyList<ZyvoJob>()) }
    var savedJobs by remember { mutableStateOf(emptyList<ZyvoJob>()) }
    var applications by remember { mutableStateOf(emptyList<ZyvoJob>()) }
    var selectedTab by remember { mutableStateOf("Open roles") }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var company by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var employmentType by remember { mutableStateOf("full_time") }
    var employmentFilter by remember { mutableStateOf("All") }
    var searchQuery by remember { mutableStateOf("") }
    var applicationNote by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var jobToArchive by remember { mutableStateOf<ZyvoJob?>(null) }

    fun refresh() {
        loading = true
        val load = when (selectedTab) {
            "Saved" -> api::savedJobs
            "Applications" -> api::myApplications
            else -> api::jobs
        }
        load(token) { result ->
            result.fold(
                onSuccess = {
                    when (selectedTab) {
                        "Saved" -> savedJobs = it
                        "Applications" -> applications = it
                        else -> jobs = it
                    }
                    loading = false
                },
                onFailure = { message = it.message ?: "Jobs could not be loaded."; loading = false }
            )
        }
    }
    val visibleJobs = when (selectedTab) {
        "Saved" -> savedJobs
        "Applications" -> applications
        else -> jobs
    }.filter { job ->
        (employmentFilter == "All" || job.employmentType == employmentFilter) &&
            (searchQuery.isBlank() || listOf(job.title, job.company, job.location, job.description)
                .any { it.contains(searchQuery.trim(), ignoreCase = true) })
    }
    LaunchedEffect(token, selectedTab) { refresh() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Post a job", color = ZyvoTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                ZyvoField(title, { title = it.take(160) }, "Role", singleLine = true)
                ZyvoField(company, { company = it.take(120) }, "Company", singleLine = true)
                ZyvoField(location, { location = it.take(120) }, "Location", singleLine = true)
                ZyvoField(description, { description = it.take(6000) }, "Job description", minLines = 3)
                Text("Employment type", color = ZyvoMuted, fontSize = 12.sp)
                val employmentTypes = listOf(
                    "full_time" to "Full-time",
                    "part_time" to "Part-time",
                    "contract" to "Contract",
                    "internship" to "Internship"
                )
                employmentTypes.chunked(2).forEach { rowTypes ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowTypes.forEach { (value, label) ->
                            Button(
                                onClick = { employmentType = value },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (employmentType == value) ZyvoPurple else ZyvoPanelLight
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp)
                            ) { Text(label, fontSize = 11.sp) }
                        }
                    }
                }
                Button(
                    onClick = {
                        saving = true
                        message = null
                        api.createJob(token, title, company, location, description, employmentType) { result ->
                            result.fold(
                                onSuccess = {
                                    title = ""
                                    company = ""
                                    location = ""
                                    description = ""
                                    employmentType = "full_time"
                                    saving = false
                                    message = "Job listing published."
                                    refresh()
                                },
                                onFailure = {
                                    saving = false
                                    message = it.message ?: "Job listing could not be published."
                                }
                            )
                        }
                    },
                    enabled = !saving && title.isNotBlank() && company.isNotBlank() && description.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = ZyvoPurple)
                ) { Text(if (saving) "Publishing..." else "Publish job") }
                message?.let { Text(it, color = ZyvoMuted, fontSize = 12.sp) }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Open roles", "Saved", "Applications").forEach { tab ->
                    Button(
                        onClick = { selectedTab = tab },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selectedTab == tab) ZyvoPurple else ZyvoPanelLight
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp)
                    ) { Text(tab, fontSize = 11.sp) }
                }
            }
        }
        item {
            ZyvoField(
                searchQuery,
                { searchQuery = it.take(100) },
                "Search roles, companies, locations",
                singleLine = true
            )
        }
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                (listOf("All") + listOf(
                    "full_time" to "Full-time",
                    "part_time" to "Part-time",
                    "contract" to "Contract",
                    "internship" to "Internships"
                ).map { it.first }).forEach { filter ->
                    val label = when (filter) {
                        "full_time" -> "Full-time"
                        "part_time" -> "Part-time"
                        "contract" -> "Contract"
                        "internship" -> "Internships"
                        else -> "All types"
                    }
                    Button(
                        onClick = { employmentFilter = filter },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (employmentFilter == filter) ZyvoPurple else ZyvoPanelLight
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp)
                    ) { Text(label, fontSize = 10.sp) }
                }
            }
        }
        if (selectedTab == "Open roles") item {
            ZyvoField(
                applicationNote,
                { applicationNote = it.take(2000) },
                "Optional application cover note",
                minLines = 2
            )
        }
        item { Text(selectedTab, color = ZyvoTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        if (loading) item { CircularProgressIndicator(color = ZyvoBlue) }
        if (!loading && visibleJobs.isEmpty()) item {
            ZyvoMessageCard(
                when (selectedTab) {
                    "Saved" -> "No saved jobs"
                    "Applications" -> "No applications yet"
                    else -> if (searchQuery.isBlank()) "No jobs posted yet" else "No matching jobs"
                },
                when (selectedTab) {
                    "Saved" -> "Save an opening to keep it here."
                    "Applications" -> "Applications you submit will appear here."
                    else -> if (searchQuery.isBlank()) {
                        "Job openings shared by the community will appear here."
                    } else {
                        "Try a different title, company, or location."
                    }
                }
            )
        }
        items(visibleJobs, key = { it.id }) { job ->
            Surface(color = ZyvoPanel, shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(job.title, color = ZyvoTextPrimary, fontWeight = FontWeight.Bold)
                    Text(
                        "${job.company} · ${job.location} · ${job.employmentType.replace('_', ' ')}",
                        color = ZyvoBlue,
                        fontSize = 12.sp
                    )
                    if (!job.active) {
                        Text("Listing removed · application history retained", color = ZyvoMuted, fontSize = 11.sp)
                    }
                    Text(job.description, color = ZyvoMuted, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (selectedTab == "Open roles" && job.ownedByMe && job.active) {
                            TextButton(onClick = { jobToArchive = job }) { Text("Remove listing") }
                        }
                        if (selectedTab != "Applications") {
                            Button(
                                onClick = {
                                    api.setJobSaved(token, job.id, !job.savedByMe) { result ->
                                        result.fold(
                                            onSuccess = {
                                                message = if (job.savedByMe) "Job removed from saved list." else "Job saved."
                                                refresh()
                                            },
                                            onFailure = { message = it.message ?: "Job could not be saved." }
                                        )
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = ZyvoPanelLight)
                            ) { Text(if (job.savedByMe) "Saved" else "Save job") }
                        }
                        Button(
                            onClick = {
                                api.applyForJob(token, job.id, applicationNote.trim()) { result ->
                                    result.fold(
                                        onSuccess = {
                                            applicationNote = ""
                                            message = "Application submitted."
                                            refresh()
                                        },
                                        onFailure = { message = it.message ?: "Application could not be submitted." }
                                    )
                                }
                            },
                            enabled = job.active && !job.appliedByMe && selectedTab != "Applications",
                            colors = ButtonDefaults.buttonColors(containerColor = ZyvoPurple)
                        ) {
                            Text(
                                when {
                                    !job.active -> "Closed"
                                    job.appliedByMe || selectedTab == "Applications" -> "Applied"
                                    else -> "Apply"
                                }
                            )
                        }
                    }
                }
            }
        }
    }
    jobToArchive?.let { job ->
        AlertDialog(
            onDismissRequest = { jobToArchive = null },
            title = { Text("Remove this job listing?") },
            text = { Text("It will no longer appear in open roles. Saved jobs and submitted applications will remain in their owners' history.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        api.archiveJob(token, job.id) { result ->
                            result.fold(
                                onSuccess = {
                                    jobToArchive = null
                                    message = "Job listing removed. Application history is preserved."
                                    refresh()
                                },
                                onFailure = {
                                    jobToArchive = null
                                    message = it.message ?: "Job listing could not be removed."
                                }
                            )
                        }
                    }
                ) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { jobToArchive = null }) { Text("Cancel") } }
        )
    }
}

@Composable
internal fun ZyvoMarketScreen(
    api: ZyvoApiClient,
    token: String,
    onStartPayment: (ZyvoCheckoutOrder, (Result<ZyvoMarketOrder>) -> Unit) -> Unit
) {
    var products by remember { mutableStateOf(emptyList<ZyvoProduct>()) }
    var cart by remember { mutableStateOf<ZyvoCart?>(null) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var checkoutLoading by remember { mutableStateOf(false) }
    var pendingOrderId by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        loading = true
        api.products(token) { result ->
            result.fold(
                onSuccess = { products = it; loading = false },
                onFailure = { message = it.message ?: "Products could not be loaded."; loading = false }
            )
        }
        api.cart(token) { result ->
            result.fold(
                onSuccess = { cart = it },
                onFailure = { message = it.message ?: "Your cart could not be loaded." }
            )
        }
    }
    LaunchedEffect(token) { refresh() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("List a product", color = ZyvoTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                ZyvoField(title, { title = it.take(120) }, "Product name", singleLine = true)
                ZyvoField(description, { description = it.take(4000) }, "Description", minLines = 2)
                ZyvoField(price, { value -> price = value.filter { it.isDigit() || it == '.' }.take(12) }, "Price in ₹", singleLine = true)
                Button(
                    onClick = {
                        val priceMinor = try {
                            BigDecimal(price).movePointRight(2).longValueExact()
                        } catch (_: NumberFormatException) {
                            null
                        } catch (_: ArithmeticException) {
                            null
                        }
                        if (priceMinor == null || priceMinor < 0) {
                            message = "Enter a valid product price."
                        } else {
                            saving = true
                            message = null
                            api.createProduct(token, title, description, priceMinor) { result ->
                                result.fold(
                                    onSuccess = {
                                        title = ""
                                        description = ""
                                        price = ""
                                        saving = false
                                        message = "Product published."
                                        refresh()
                                    },
                                    onFailure = {
                                        saving = false
                                        message = it.message ?: "Product could not be published."
                                    }
                                )
                            }
                        }
                    },
                    enabled = !saving && title.isNotBlank() && price.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = ZyvoPurple)
                ) { Text(if (saving) "Publishing..." else "Publish product") }
                message?.let { Text(it, color = ZyvoMuted, fontSize = 12.sp) }
            }
        }
        item {
            Surface(color = ZyvoPanelLight, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Cart · ₹${"%.2f".format((cart?.totalMinor ?: 0L) / 100.0)}",
                        color = ZyvoTextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text("${cart?.items?.sumOf { it.quantity } ?: 0} items", color = ZyvoMuted, fontSize = 12.sp)
                    Button(
                        onClick = {
                            checkoutLoading = true
                            message = null
                            val existingOrderId = pendingOrderId
                            if (existingOrderId != null) {
                                api.marketOrder(token, existingOrderId) { result ->
                                    result.fold(
                                        onSuccess = { order ->
                                            if (order.status == "paid") {
                                                pendingOrderId = null
                                                message = "Payment confirmed. Your cart has been updated."
                                                refresh()
                                            } else {
                                                message = "Payment is not confirmed yet. Please do not pay again; check this order shortly."
                                            }
                                            checkoutLoading = false
                                        },
                                        onFailure = {
                                            message = it.message ?: "Order status could not be checked."
                                            checkoutLoading = false
                                        }
                                    )
                                }
                            } else {
                                api.checkout(token) { result ->
                                    result.fold(
                                        onSuccess = { order ->
                                            pendingOrderId = order.id
                                            onStartPayment(order) { paymentResult ->
                                                paymentResult.fold(
                                                    onSuccess = { paidOrder ->
                                                        if (paidOrder.status == "paid") {
                                                            pendingOrderId = null
                                                            message = "Payment confirmed. Your cart has been updated."
                                                            refresh()
                                                        } else {
                                                            message = "Payment is awaiting provider confirmation. Do not pay again; check the order shortly."
                                                        }
                                                        checkoutLoading = false
                                                    },
                                                    onFailure = {
                                                        val failureMessage = it.message ?: "Payment could not be verified."
                                                        if (failureMessage == "Payment cancelled.") pendingOrderId = null
                                                        message = if (pendingOrderId != null) {
                                                            "Payment status is not confirmed. Do not pay again; use Check payment status."
                                                        } else {
                                                            failureMessage
                                                        }
                                                        checkoutLoading = false
                                                        refresh()
                                                    }
                                                )
                                            }
                                        },
                                        onFailure = {
                                            message = it.message ?: "Checkout is unavailable."
                                            checkoutLoading = false
                                        }
                                    )
                                }
                            }
                        },
                        enabled = !checkoutLoading && (pendingOrderId != null || cart?.items?.isNotEmpty() == true),
                        colors = ButtonDefaults.buttonColors(containerColor = ZyvoBlue)
                    ) {
                        Text(
                            when {
                                checkoutLoading -> "Checking payment..."
                                pendingOrderId != null -> "Check payment status"
                                else -> "Proceed to checkout"
                            }
                        )
                    }
                }
            }
        }
        item { Text("Community marketplace", color = ZyvoTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        if (loading) item { CircularProgressIndicator(color = ZyvoBlue) }
        if (!loading && products.isEmpty()) item {
            ZyvoMessageCard("No products yet", "Products published by Zyvo creators will appear here.")
        }
        items(products, key = { it.id }) { product ->
            var confirmDelete by remember(product.id) { mutableStateOf(false) }
            var deleting by remember(product.id) { mutableStateOf(false) }
            Surface(color = ZyvoPanel, shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(product.title, color = ZyvoTextPrimary, fontWeight = FontWeight.Bold)
                    Text(product.description, color = ZyvoMuted, fontSize = 13.sp)
                    Text("₹${"%.2f".format(product.priceMinor / 100.0)} · ${product.sellerName}", color = ZyvoBlue, fontSize = 12.sp)
                    if (product.ownedByMe) {
                        TextButton(onClick = { confirmDelete = true }, enabled = !deleting) {
                            Text(if (deleting) "Deleting..." else "Delete product")
                        }
                    }
                    Button(
                        onClick = {
                            api.addToCart(token, product.id, 1) { result ->
                                result.fold(
                                    onSuccess = { message = "Added to your cart."; refresh() },
                                    onFailure = { message = it.message ?: "Could not add this product." }
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ZyvoPanelLight)
                    ) { Text("Add to cart") }
                }
            }
            if (confirmDelete) {
                AlertDialog(
                    onDismissRequest = { if (!deleting) confirmDelete = false },
                    title = { Text("Delete this product?") },
                    text = { Text("It will be removed from the marketplace and buyers' carts. Existing order history will remain.") },
                    confirmButton = {
                        TextButton(
                            enabled = !deleting,
                            onClick = {
                                deleting = true
                                api.deleteProduct(token, product.id) { result ->
                                    result.fold(
                                        onSuccess = {
                                            deleting = false
                                            confirmDelete = false
                                            message = "Product deleted."
                                            refresh()
                                        },
                                        onFailure = {
                                            deleting = false
                                            message = it.message ?: "Product could not be deleted."
                                            confirmDelete = false
                                        }
                                    )
                                }
                            }
                        ) { Text("Delete") }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmDelete = false }, enabled = !deleting) { Text("Cancel") }
                    }
                )
            }
        }
    }
}

@Composable
internal fun ZyvoField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    singleLine: Boolean = false,
    minLines: Int = 1
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = singleLine,
        minLines = minLines,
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
}

@Composable
internal fun ZyvoMessageCard(title: String, detail: String) {
    Surface(color = ZyvoPanel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, color = ZyvoTextPrimary, fontWeight = FontWeight.Bold)
            Text(detail, color = ZyvoMuted, fontSize = 13.sp)
        }
    }
}