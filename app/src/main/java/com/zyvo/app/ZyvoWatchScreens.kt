package com.zyvo.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun ZyvoWatchScreen(
    api: ZyvoApiClient,
    token: String,
    currentPage: ZyvoPage,
    navigate: (ZyvoPage) -> Unit
) {
    var sourceFilter by remember { mutableStateOf<String?>(null) }
    var sortFilter by remember { mutableStateOf("latest") }
    Column(Modifier.fillMaxSize().background(ZyvoBackground)) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                ZyvoPage.Videos to "Videos",
                ZyvoPage.WatchHistory to "History",
                ZyvoPage.Playlists to "Playlists",
                ZyvoPage.CreatorAnalytics to "Analytics"
            ).forEach { (page, label) ->
                Button(
                    onClick = { navigate(page) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (currentPage == page) ZyvoPurple else ZyvoPanel,
                        contentColor = if (currentPage == page) Color.White else ZyvoTextPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                ) { Text(label, fontSize = 12.sp) }
            }
        }
        if (currentPage == ZyvoPage.Videos) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf<Pair<String?, String>>(null to "All", "upload" to "Zyvo", "external" to "External").forEach { (value, label) ->
                    WatchFilterChip(label, sourceFilter == value) { sourceFilter = value }
                }
                Spacer(Modifier.width(8.dp))
                listOf("latest" to "Latest", "trending" to "Trending").forEach { (value, label) ->
                    WatchFilterChip(label, sortFilter == value) { sortFilter = value }
                }
            }
        }
        when (currentPage) {
            ZyvoPage.WatchHistory -> ZyvoWatchHistoryScreen(api, token)
            ZyvoPage.Playlists -> ZyvoPlaylistsScreen(api, token)
            ZyvoPage.CreatorAnalytics -> ZyvoCreatorAnalyticsScreen(api, token)
            else -> ZyvoFeedScreen(
                api, token, "video", false,
                modifier = Modifier.weight(1f),
                sort = sortFilter,
                source = sourceFilter
            )
        }
    }
}

@Composable
private fun ZyvoWatchHistoryScreen(api: ZyvoApiClient, token: String) {
    var posts by remember { mutableStateOf(emptyList<ZyvoPost>()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val context = LocalContext.current

    fun refresh() {
        loading = true
        error = null
        api.watchHistory(token) { result ->
            result.fold(
                onSuccess = { posts = it; loading = false },
                onFailure = { error = it.message ?: "Watch history could not be loaded."; loading = false }
            )
        }
    }
    LaunchedEffect(token) { refresh() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Recently watched", color = ZyvoTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (posts.isNotEmpty()) {
                    TextButton(onClick = { confirmClear = true }) { Text("Clear history") }
                }
            }
        }
        if (loading) item { CircularProgressIndicator(color = ZyvoBlue) }
        error?.let { message ->
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(message, color = Color(0xFFD7465F), fontSize = 13.sp)
                    Button(onClick = ::refresh) { Text("Retry") }
                }
            }
        }
        if (!loading && error == null && posts.isEmpty()) {
            item { ZyvoMessageCard("No watch history yet", "Videos you start watching will appear here.") }
        }
        items(posts, key = { it.id }) { post ->
            ZyvoPostCard(
                post = post,
                api = api,
                token = token,
                onLike = {
                    api.setLiked(token, post.id, !post.likedByMe) { result ->
                        result.fold(
                            onSuccess = { refresh() },
                            onFailure = { error = it.message ?: "Like could not be saved." }
                        )
                    }
                },
                onComments = null,
                onSave = {
                    api.setSaved(token, post.id, !post.savedByMe) { result ->
                        result.fold(
                            onSuccess = { refresh() },
                            onFailure = { error = it.message ?: "Video could not be saved." }
                        )
                    }
                },
                onShare = { sharePostForWatch(context, post) },
                onDelete = if (post.ownedByMe) {
                    {
                        api.deletePost(token, post.id) { result ->
                            result.fold(
                                onSuccess = { cleanupPending ->
                                    refresh()
                                    if (cleanupPending) error = "Video deleted, but its media file needs cleanup."
                                },
                                onFailure = { error = it.message ?: "Your video could not be deleted." }
                            )
                        }
                    }
                } else null,
                onVideoStarted = {
                    api.recordVideoWatch(token, post.id) { result ->
                        result.onFailure { error = it.message ?: "Watch history could not be saved." }
                    }
                }
            )
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear watch history?") },
            text = { Text("This removes your saved viewing history. It will not delete the videos.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    api.clearWatchHistory(token) { result ->
                        result.fold(
                            onSuccess = { posts = emptyList() },
                            onFailure = { error = it.message ?: "Watch history could not be cleared." }
                        )
                    }
                }) { Text("Clear", color = Color(0xFFD7465F)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ZyvoPlaylistsScreen(api: ZyvoApiClient, token: String) {
    var playlists by remember { mutableStateOf(emptyList<ZyvoPlaylist>()) }
    var videos by remember { mutableStateOf(emptyList<ZyvoPost>()) }
    var selectedPlaylist by remember { mutableStateOf<ZyvoPlaylist?>(null) }
    var selectedItems by remember { mutableStateOf(emptyList<ZyvoPost>()) }
    var title by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    fun loadPlaylists() {
        api.playlists(token) { result ->
            result.fold(
                onSuccess = { playlists = it; loading = false },
                onFailure = { error = it.message ?: "Playlists could not be loaded."; loading = false }
            )
        }
    }
    fun loadSelected(playlistId: String) {
        api.playlistItems(token, playlistId) { result ->
            result.fold(
                onSuccess = { selectedItems = it },
                onFailure = { error = it.message ?: "Playlist items could not be loaded." }
            )
        }
    }
    LaunchedEffect(token) {
        loadPlaylists()
        api.feed(token, type = "video") { result ->
            result.fold(
                onSuccess = { videos = it },
                onFailure = { error = it.message ?: "Videos could not be loaded." }
            )
        }
        api.feed(token, type = "audio") { result ->
            result.fold(
                onSuccess = { tracks -> videos = videos.filterNot { it.contentType == "audio" } + tracks },
                onFailure = { error = it.message ?: "Music tracks could not be loaded." }
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Your playlists", color = ZyvoTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            ZyvoField(title, { title = it.take(80) }, "New playlist name", singleLine = true)
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = {
                    saving = true
                    error = null
                    api.createPlaylist(token, title) { result ->
                        result.fold(
                            onSuccess = {
                                title = ""
                                saving = false
                                selectedPlaylist = it
                                selectedItems = emptyList()
                                message = "Playlist created."
                                loadPlaylists()
                            },
                            onFailure = {
                                saving = false
                                error = it.message ?: "Playlist could not be created."
                            }
                        )
                    }
                },
                enabled = !saving && title.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = ZyvoPurple)
            ) { Text(if (saving) "Creating..." else "Create playlist") }
            message?.let { Text(it, color = ZyvoBlue, fontSize = 12.sp) }
            error?.let { Text(it, color = Color(0xFFD7465F), fontSize = 12.sp) }
        }
        if (loading) item { CircularProgressIndicator(color = ZyvoBlue) }
        if (!loading && playlists.isEmpty()) item {
            ZyvoMessageCard("No playlists yet", "Create one above, then add videos or tracks.")
        }
        items(playlists, key = { it.id }) { playlist ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = if (selectedPlaylist?.id == playlist.id) ZyvoPanelLight else ZyvoPanel,
                shape = RoundedCornerShape(14.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            playlist.title,
                            color = ZyvoTextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable {
                                selectedPlaylist = playlist
                                loadSelected(playlist.id)
                            }
                        )
                        Text("${playlist.itemCount} items", color = ZyvoMuted, fontSize = 11.sp)
                    }
                    TextButton(onClick = {
                        api.deletePlaylist(token, playlist.id) { result ->
                            result.fold(
                                onSuccess = {
                                    if (selectedPlaylist?.id == playlist.id) {
                                        selectedPlaylist = null
                                        selectedItems = emptyList()
                                    }
                                    loadPlaylists()
                                },
                                onFailure = { error = it.message ?: "Playlist could not be deleted." }
                            )
                        }
                    }) { Text("Delete", color = Color(0xFFD7465F)) }
                }
            }
        }
        selectedPlaylist?.let { playlist ->
            item { Text("In ${playlist.title}", color = ZyvoTextPrimary, fontWeight = FontWeight.Bold) }
            if (selectedItems.isEmpty()) {
            item { ZyvoMessageCard("Playlist is empty", "Add videos or tracks from the list below.") }
            }
            items(selectedItems, key = { "selected-${it.id}" }) { post ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ZyvoPostCard(
                        post = post,
                        api = api,
                        token = token,
                        onLike = {
                            api.setLiked(token, post.id, !post.likedByMe) { result ->
                                result.fold(
                                    onSuccess = { loadSelected(playlist.id) },
                                    onFailure = { error = it.message ?: "Like could not be saved." }
                                )
                            }
                        },
                        onComments = null,
                        onSave = {
                            api.setSaved(token, post.id, !post.savedByMe) { result ->
                                result.fold(
                                    onSuccess = { loadSelected(playlist.id) },
                                    onFailure = { error = it.message ?: "Video could not be saved." }
                                )
                            }
                        },
                        onShare = { sharePostForWatch(context, post) },
                        onDelete = if (post.ownedByMe) {
                            {
                                api.deletePost(token, post.id) { result ->
                                    result.fold(
                                        onSuccess = { cleanupPending ->
                                            loadSelected(playlist.id)
                                            loadPlaylists()
                                            if (cleanupPending) error = "Video deleted, but its media file needs cleanup."
                                        },
                                        onFailure = { error = it.message ?: "Your video could not be deleted." }
                                    )
                                }
                            }
                        } else null,
                        onVideoStarted = {
                            api.recordVideoWatch(token, post.id) { result ->
                                result.onFailure { error = it.message ?: "Watch history could not be saved." }
                            }
                        }
                    )
                    TextButton(onClick = {
                        api.removeFromPlaylist(token, playlist.id, post.id) { result ->
                            result.fold(
                                onSuccess = {
                                    selectedItems = selectedItems.filterNot { it.id == post.id }
                                    loadPlaylists()
                                },
                                onFailure = { error = it.message ?: "Video could not be removed from this playlist." }
                            )
                        }
                    }) { Text("Remove from playlist") }
                }
            }
        }
        item {
            Text(
                if (selectedPlaylist == null) "Choose a playlist above to add videos" else "Add videos",
                color = ZyvoTextPrimary,
                fontWeight = FontWeight.Bold
            )
        }
        if (selectedPlaylist != null) {
            items(videos.filterNot { video -> selectedItems.any { it.id == video.id } }, key = { "available-${it.id}" }) { post ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ZyvoPostCard(
                        post = post,
                        api = api,
                        token = token,
                        onLike = {
                            api.setLiked(token, post.id, !post.likedByMe) { result ->
                                result.fold(
                                    onSuccess = { updated -> videos = videos.map { if (it.id == updated.id) updated else it } },
                                    onFailure = { error = it.message ?: "Like could not be saved." }
                                )
                            }
                        },
                        onComments = null,
                        onSave = {
                            api.setSaved(token, post.id, !post.savedByMe) { result ->
                                result.fold(
                                    onSuccess = {
                                        videos = videos.map {
                                            if (it.id == post.id) it.copy(savedByMe = !post.savedByMe) else it
                                        }
                                    },
                                    onFailure = { error = it.message ?: "Video could not be saved." }
                                )
                            }
                        },
                        onShare = { sharePostForWatch(context, post) },
                        onDelete = if (post.ownedByMe) {
                            {
                                api.deletePost(token, post.id) { result ->
                                    result.fold(
                                        onSuccess = {
                                            videos = videos.filterNot { it.id == post.id }
                                            loadPlaylists()
                                        },
                                        onFailure = { error = it.message ?: "Your video could not be deleted." }
                                    )
                                }
                            }
                        } else null,
                        onVideoStarted = {
                            api.recordVideoWatch(token, post.id) { result ->
                                result.onFailure { error = it.message ?: "Watch history could not be saved." }
                            }
                        }
                    )
                    Button(
                        onClick = {
                            api.addToPlaylist(token, selectedPlaylist!!.id, post.id) { result ->
                                result.fold(
                                    onSuccess = {
                                        loadSelected(selectedPlaylist!!.id)
                                        loadPlaylists()
                                    },
                                    onFailure = { error = it.message ?: "Video could not be added." }
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ZyvoPanelLight)
                    ) { Text("Add to ${selectedPlaylist!!.title}") }
                }
            }
        }
    }
}

@Composable
private fun ZyvoCreatorAnalyticsScreen(api: ZyvoApiClient, token: String) {
    var analytics by remember { mutableStateOf<ZyvoCreatorAnalytics?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        loading = true
        error = null
        api.creatorAnalytics(token) { result ->
            result.fold(
                onSuccess = { analytics = it; loading = false },
                onFailure = { error = it.message ?: "Creator analytics could not be loaded."; loading = false }
            )
        }
    }
    LaunchedEffect(token) { refresh() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Creator analytics", color = ZyvoTextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text("Your video activity across Zyvo", color = ZyvoMuted, fontSize = 12.sp)
        }
        if (loading) item { CircularProgressIndicator(color = ZyvoBlue) }
        error?.let { message ->
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(message, color = Color(0xFFD7465F), fontSize = 13.sp)
                    Button(onClick = ::refresh) { Text("Retry") }
                }
            }
        }
        analytics?.let { data ->
            item { AnalyticsMetric("Videos published", data.videoCount) }
            item { AnalyticsMetric("Total views", data.totalViews) }
            item { AnalyticsMetric("Unique viewers", data.uniqueViewers) }
            item { AnalyticsMetric("Likes", data.totalLikes) }
            item { AnalyticsMetric("Comments", data.totalComments) }
            item { Text("Views are recorded when video playback begins on a Zyvo client.", color = ZyvoMuted, fontSize = 11.sp) }
        }
    }
}

@Composable
private fun AnalyticsMetric(label: String, value: Int) {
    Surface(color = ZyvoPanel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = ZyvoMuted, fontSize = 13.sp)
            Text(value.toString(), color = ZyvoTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}

private fun sharePostForWatch(context: Context, post: ZyvoPost) {
    val mediaUrl = post.mediaUrl?.let { media ->
        if (media.startsWith("https://")) media else "${BuildConfig.ZYVO_API_BASE_URL.trimEnd('/')}$media"
    }
    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_TEXT, buildString {
            append("${post.author.displayName} on Zyvo")
            if (post.body.isNotBlank()) append("\n${post.body}")
            if (mediaUrl != null) append("\n$mediaUrl")
        })
    }
    context.startActivity(android.content.Intent.createChooser(intent, "Share Zyvo video"))
}

@Composable
internal fun ZyvoWorkspaceScreen(api: ZyvoApiClient, token: String) {
    var uploads by remember { mutableStateOf(emptyList<ZyvoPost>()) }
    var selectedType by remember { mutableStateOf("All") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    fun refresh() {
        loading = true
        error = null
        api.ownUploads(token) { result ->
            result.fold(
                onSuccess = { uploads = it; loading = false },
                onFailure = { error = it.message ?: "Your uploads could not be loaded."; loading = false }
            )
        }
    }
    val visibleUploads = uploads.filter { post ->
        selectedType == "All" || post.contentType == selectedType
    }

    LaunchedEffect(token) { refresh() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("My uploads", color = ZyvoTextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text("Manage and remove posts, videos, and tracks you published.", color = ZyvoMuted, fontSize = 12.sp)
        }
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("All", "post", "video", "audio", "story").forEach { type ->
                    Button(
                        onClick = { selectedType = type },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selectedType == type) ZyvoPurple else ZyvoPanel
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            when (type) {
                                "post" -> "Posts"
                                "video" -> "Videos"
                                "audio" -> "Tracks"
                                "story" -> "Stories"
                                else -> "All"
                            },
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
        if (loading) item { CircularProgressIndicator(color = ZyvoBlue) }
        error?.let { message ->
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(message, color = Color(0xFFD7465F), fontSize = 13.sp)
                    Button(onClick = ::refresh) { Text("Retry") }
                }
            }

        }
        if (!loading && error == null && visibleUploads.isEmpty()) {
            item {
                ZyvoMessageCard(
                    when (selectedType) {
                        "video" -> "No videos yet"
                        "audio" -> "No tracks yet"
                        "story" -> "No stories yet"
                        "post" -> "No posts yet"
                        else -> "No uploads yet"
                    },
                    "Anything you publish will be available to manage here."
                )
            }
        }
        items(visibleUploads, key = { it.id }) { post ->
            ZyvoPostCard(
                post = post,
                api = api,
                token = token,
                onLike = {
                    api.setLiked(token, post.id, !post.likedByMe) { result ->
                        result.fold(
                            onSuccess = { updated -> uploads = uploads.map { if (it.id == updated.id) updated else it } },
                            onFailure = { error = it.message ?: "Like could not be saved." }
                        )
                    }
                },
                onComments = null,
                onSave = {
                    api.setSaved(token, post.id, !post.savedByMe) { result ->
                        result.fold(
                            onSuccess = {
                                uploads = uploads.map {
                                    if (it.id == post.id) it.copy(savedByMe = !post.savedByMe) else it
                                }
                            },
                            onFailure = { error = it.message ?: "Upload could not be saved." }
                        )
                    }
                },
                onShare = { sharePostForWatch(context, post) },
                onDelete = {
                    api.deletePost(token, post.id) { result ->
                        result.fold(
                            onSuccess = { cleanupPending ->
                                uploads = uploads.filterNot { it.id == post.id }
                                if (cleanupPending) error = "Upload deleted, but its media file needs cleanup."
                            },
                            onFailure = { error = it.message ?: "Your upload could not be deleted." }
                        )
                    }
                },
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
}

@Composable
internal fun ZyvoSubscriptionsScreen(api: ZyvoApiClient, token: String) {
    var creators by remember { mutableStateOf(emptyList<ZyvoUser>()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        loading = true
        error = null
        api.followingCreators(token) { result ->
            result.fold(
                onSuccess = { creators = it; loading = false },
                onFailure = { error = it.message ?: "Subscriptions could not be loaded."; loading = false }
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
            Text("Subscribed creators", color = ZyvoTextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text("New posts from these creators appear in your feed.", color = ZyvoMuted, fontSize = 12.sp)
        }
        if (loading) item { CircularProgressIndicator(color = ZyvoBlue) }
        error?.let { message ->
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(message, color = Color(0xFFD7465F), fontSize = 13.sp)
                    Button(onClick = ::refresh) { Text("Retry") }
                }
            }
        }
        if (!loading && error == null && creators.isEmpty()) {
            item { ZyvoMessageCard("No subscriptions yet", "Subscribe to a creator from a video or music post.") }
        }
        items(creators, key = { it.id }) { creator ->
            Surface(color = ZyvoPanel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(creator.displayName, color = ZyvoTextPrimary, fontWeight = FontWeight.SemiBold)
                        Text("@${creator.username}", color = ZyvoMuted, fontSize = 12.sp)
                    }
                    TextButton(onClick = {
                        api.setFollowing(token, creator.id, false) { result ->
                            result.fold(
                                onSuccess = { creators = creators.filterNot { it.id == creator.id } },
                                onFailure = { error = it.message ?: "Subscription could not be removed." }
                            )
                        }
                    }) { Text("Unsubscribe", color = Color(0xFFD7465F)) }
                }
            }
        }
    }
}

@Composable
private fun WatchFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) ZyvoPurple else ZyvoPanel,
            contentColor = if (selected) Color.White else ZyvoTextPrimary
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
    ) { Text(label, fontSize = 12.sp) }
}