package com.zyvo.app

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.util.concurrent.Executors

internal data class ZyvoUser(
    val id: String,
    val username: String,
    val displayName: String,
    val bio: String,
    val avatarUrl: String?,
    val coverUrl: String? = null,
    val websiteUrl: String = ""
)

internal data class ZyvoSession(val user: ZyvoUser, val token: String)
internal data class ZyvoUploadedMedia(val mediaUrl: String, val contentType: String, val sizeBytes: Long)
internal data class ZyvoSpotifyTrack(
    val id: String,
    val title: String,
    val artists: List<String>,
    val album: String,
    val artworkUrl: String?,
    val spotifyUrl: String
)

internal data class ZyvoPost(
    val id: String,
    val contentType: String,
    val body: String,
    val mediaUrl: String?,
    val category: String?,
    val subcategory: String?,
    val createdAt: String,
    val author: ZyvoUser,
    val likeCount: Int,
    val commentCount: Int,
    val likedByMe: Boolean,
    val savedByMe: Boolean,
    val ownedByMe: Boolean,
    val followingCreator: Boolean,
    val title: String = "",
    val sourceType: String = "upload",
    val externalPlatform: String? = null,
    val externalVideoId: String? = null,
    val externalUrl: String? = null,
    val thumbnailUrl: String? = null,
    val tags: List<String> = emptyList(),
    val visibility: String = "public",
    val viewCount: Int = 0
)
internal data class ZyvoPlaylist(val id: String, val title: String, val itemCount: Int)
internal data class ZyvoCreatorAnalytics(
    val videoCount: Int,
    val totalViews: Int,
    val uniqueViewers: Int,
    val totalLikes: Int,
    val totalComments: Int
)
internal data class ZyvoProfileSummary(
    val followers: Int,
    val following: Int,
    val posts: Int,
    val videos: Int,
    val tracks: Int,
    val savedItems: Int,
    val playlists: Int,
    val coursesCreated: Int,
    val coursesEnrolled: Int,
    val applications: Int,
    val totalViews: Int,
    val uniqueViewers: Int
)
internal data class ZyvoComment(val id: String, val body: String, val createdAt: String, val author: ZyvoUser)
internal data class ZyvoNotification(
    val id: String,
    val type: String,
    val createdAt: String,
    val readAt: String?,
    val actor: ZyvoUser
)

internal data class ZyvoProduct(
    val id: String,
    val title: String,
    val description: String,
    val priceMinor: Long,
    val currency: String,
    val imageUrl: String?,
    val sellerName: String,
    val ownedByMe: Boolean = false
)

internal data class ZyvoCourse(
    val id: String,
    val title: String,
    val description: String,
    val mediaUrl: String?,
    val creatorName: String,
    val priceMinor: Long,
    val productId: String?,
    val enrolledByMe: Boolean,
    val ownedByMe: Boolean,
    val archived: Boolean = false
)
internal data class ZyvoQuizQuestion(
    val id: String,
    val question: String,
    val options: List<String>,
    val explanation: String?
)
internal data class ZyvoCourseLesson(
    val id: String,
    val title: String,
    val content: String,
    val example: String,
    val exercise: String,
    val position: Int,
    val completed: Boolean,
    val scorePercent: Int?,
    val questions: List<ZyvoQuizQuestion>
)
internal data class ZyvoCourseProgress(
    val lessonCount: Int,
    val completedCount: Int,
    val percentComplete: Int
)
internal data class ZyvoLessonResult(val scorePercent: Int, val passed: Boolean, val completed: Boolean)

internal data class ZyvoJob(
    val id: String,
    val title: String,
    val company: String,
    val location: String,
    val description: String,
    val employerName: String,
    val savedByMe: Boolean = false,
    val appliedByMe: Boolean = false,
    val employmentType: String = "full_time",
    val ownedByMe: Boolean = false,
    val active: Boolean = true
)

internal data class ZyvoCart(val items: List<ZyvoCartItem>, val totalMinor: Long)
internal data class ZyvoCartItem(val productId: String, val title: String, val unitPriceMinor: Long, val quantity: Int)
internal data class ZyvoCheckoutOrder(
    val id: String,
    val razorpayOrderId: String,
    val keyId: String,
    val amountMinor: Long,
    val currency: String
)
internal data class ZyvoMarketOrder(
    val id: String,
    val status: String,
    val amountMinor: Long,
    val currency: String
)
internal data class ZyvoAiJob(val id: String, val status: String, val mediaUrl: String?, val error: String?)

internal class ZyvoApiException(message: String) : IOException(message)

internal class ZyvoApiClient(
    private val baseUrl: String = BuildConfig.ZYVO_API_BASE_URL.trimEnd('/')
) {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun register(
        username: String,
        email: String,
        displayName: String,
        password: String,
        callback: (Result<ZyvoSession>) -> Unit
    ) = request(
        method = "POST",
        path = "/api/auth/register",
        token = null,
        body = JSONObject()
            .put("username", username)
            .put("email", email)
            .put("displayName", displayName)
            .put("password", password),
        parse = ::parseSession,
        callback = callback
    )

    fun login(identity: String, password: String, callback: (Result<ZyvoSession>) -> Unit) =
        request(
            method = "POST",
            path = "/api/auth/login",
            token = null,
            body = JSONObject().put("identity", identity).put("password", password),
            parse = ::parseSession,
            callback = callback
        )

    fun currentUser(token: String, callback: (Result<ZyvoUser>) -> Unit) =
        request("GET", "/api/me", token, null, { parseUser(it.getJSONObject("user")) }, callback)

    fun profileSummary(token: String, callback: (Result<ZyvoProfileSummary>) -> Unit) =
        request("GET", "/api/me/summary", token, null, {
            val summary = it.getJSONObject("summary")
            ZyvoProfileSummary(
                followers = summary.optInt("followers"),
                following = summary.optInt("following"),
                posts = summary.optInt("posts"),
                videos = summary.optInt("videos"),
                tracks = summary.optInt("tracks"),
                savedItems = summary.optInt("savedItems"),
                playlists = summary.optInt("playlists"),
                coursesCreated = summary.optInt("coursesCreated"),
                coursesEnrolled = summary.optInt("coursesEnrolled"),
                applications = summary.optInt("applications"),
                totalViews = summary.optInt("totalViews"),
                uniqueViewers = summary.optInt("uniqueViewers")
            )
        }, callback)

    fun updateProfile(
        token: String,
        displayName: String,
        bio: String,
        avatarUrl: String? = null,
        coverUrl: String? = null,
        websiteUrl: String? = null,
        clearAvatar: Boolean = false,
        clearCover: Boolean = false,
        callback: (Result<ZyvoUser>) -> Unit
    ) {
        val body = JSONObject().put("displayName", displayName).put("bio", bio)
        avatarUrl?.let { body.put("avatarUrl", it) }
        coverUrl?.let { body.put("coverUrl", it) }
        if (clearAvatar) body.put("avatarUrl", JSONObject.NULL)
        if (clearCover) body.put("coverUrl", JSONObject.NULL)
        websiteUrl?.let { body.put("websiteUrl", it) }
        request(
            "PATCH",
            "/api/me",
            token,
            body,
            { parseUser(it.getJSONObject("user")) },
            callback
        )
    }

    fun logout(token: String, callback: (Result<Unit>) -> Unit) =
        request("POST", "/api/auth/logout", token, JSONObject(), { Unit }, callback)

    fun generateStory(token: String, prompt: String, callback: (Result<String>) -> Unit) =
        request(
            "POST",
            "/api/ai/story",
            token,
            JSONObject().put("prompt", prompt),
            { it.getString("text") },
            callback
        )

    fun generateImage(token: String, prompt: String, callback: (Result<ZyvoUploadedMedia>) -> Unit) =
        request(
            "POST",
            "/api/ai/image",
            token,
            JSONObject().put("prompt", prompt),
            {
                ZyvoUploadedMedia(
                    mediaUrl = it.getString("mediaUrl"),
                    contentType = it.getString("contentType"),
                    sizeBytes = it.getLong("sizeBytes")
                )
            },
            callback
        )

    fun startVideoGeneration(
        token: String,
        prompt: String,
        duration: Int,
        imageUrl: String?,
        callback: (Result<String>) -> Unit
    ) {
        val body = JSONObject().put("prompt", prompt).put("duration", duration)
        if (imageUrl != null) body.put("imageUrl", imageUrl)
        request("POST", "/api/ai/video", token, body, { it.getString("jobId") }, callback)
    }

    fun aiJob(token: String, jobId: String, callback: (Result<ZyvoAiJob>) -> Unit) =
        request(
            "GET",
            "/api/ai/jobs/$jobId",
            token,
            null,
            {
                val job = it.getJSONObject("job")
                ZyvoAiJob(
                    id = job.getString("id"),
                    status = job.getString("status"),
                    mediaUrl = job.optString("mediaUrl").takeIf { value -> value.isNotBlank() && value != "null" },
                    error = job.optString("error").takeIf { value -> value.isNotBlank() && value != "null" }
                )
            },
            callback
        )

    fun feed(
        token: String,
        type: String? = null,
        category: String? = null,
        subcategory: String? = null,
        query: String? = null,
        sort: String = "latest",
        source: String? = null,
        callback: (Result<List<ZyvoPost>>) -> Unit
    ) {
        val parameters = buildList {
            type?.let { add("type=${encodeQueryValue(it)}") }
            category?.let { add("category=${encodeQueryValue(it)}") }
            subcategory?.let { add("subcategory=${encodeQueryValue(it)}") }
            query?.takeIf { it.isNotBlank() }?.let { add("q=${encodeQueryValue(it)}") }
            if (sort != "latest") add("sort=${encodeQueryValue(sort)}")
            source?.let { add("source=${encodeQueryValue(it)}") }
        }
        val suffix = if (parameters.isEmpty()) "" else "?${parameters.joinToString("&")}"
        request("GET", "/api/feed$suffix", token, null, { parseItems(it, ::parsePost) }, callback)
    }

    fun searchSpotify(token: String, query: String, callback: (Result<List<ZyvoSpotifyTrack>>) -> Unit) {
        val encodedQuery = URLEncoder.encode(query, Charsets.UTF_8.name())
        request("GET", "/api/music/search?q=$encodedQuery", token, null, {
            parseItems(it, "items") { item ->
                val artistArray = item.optJSONArray("artists") ?: JSONArray()
                ZyvoSpotifyTrack(
                    id = item.getString("id"),
                    title = item.getString("title"),
                    artists = List(artistArray.length()) { index -> artistArray.getString(index) },
                    album = item.optString("album"),
                    artworkUrl = item.optString("artworkUrl").takeIf { value -> value.isNotBlank() && value != "null" },
                    spotifyUrl = item.getString("spotifyUrl")
                )
            }
        }, callback)
    }

    fun savedPosts(token: String, callback: (Result<List<ZyvoPost>>) -> Unit) =
        request("GET", "/api/me/saved", token, null, { parseItems(it, ::parsePost) }, callback)

    fun ownUploads(token: String, callback: (Result<List<ZyvoPost>>) -> Unit) =
        request("GET", "/api/me/uploads", token, null, { parseItems(it, ::parsePost) }, callback)

    fun setSaved(token: String, postId: String, saved: Boolean, callback: (Result<Unit>) -> Unit) =
        request(
            if (saved) "POST" else "DELETE",
            "/api/posts/$postId/save",
            token,
            null,
            { Unit },
            callback
        )

    fun deletePost(token: String, postId: String, callback: (Result<Boolean>) -> Unit) =
        request(
            "DELETE",
            "/api/posts/$postId",
            token,
            null,
            { it.optBoolean("mediaCleanupPending") },
            callback
        )

    fun recordVideoWatch(token: String, postId: String, callback: (Result<Unit>) -> Unit) =
        request("POST", "/api/posts/$postId/watch", token, JSONObject(), { Unit }, callback)

    fun watchHistory(token: String, callback: (Result<List<ZyvoPost>>) -> Unit) =
        request("GET", "/api/me/watch-history", token, null, { parseItems(it, ::parsePost) }, callback)

    fun clearWatchHistory(token: String, callback: (Result<Unit>) -> Unit) =
        request("DELETE", "/api/me/watch-history", token, null, { Unit }, callback)

    fun creatorAnalytics(token: String, callback: (Result<ZyvoCreatorAnalytics>) -> Unit) =
        request("GET", "/api/me/creator-analytics", token, null, {
            val analytics = it.getJSONObject("analytics")
            ZyvoCreatorAnalytics(
                videoCount = analytics.optInt("videoCount"),
                totalViews = analytics.optInt("totalViews"),
                uniqueViewers = analytics.optInt("uniqueViewers"),
                totalLikes = analytics.optInt("totalLikes"),
                totalComments = analytics.optInt("totalComments")
            )
        }, callback)

    fun playlists(token: String, callback: (Result<List<ZyvoPlaylist>>) -> Unit) =
        request("GET", "/api/me/playlists", token, null, {
            parseItems(it, "items") { item ->
                ZyvoPlaylist(item.getString("id"), item.getString("title"), item.optInt("itemCount"))
            }
        }, callback)

    fun createPlaylist(token: String, title: String, callback: (Result<ZyvoPlaylist>) -> Unit) =
        request("POST", "/api/me/playlists", token, JSONObject().put("title", title), {
            val playlist = it.getJSONObject("playlist")
            ZyvoPlaylist(playlist.getString("id"), playlist.getString("title"), playlist.optInt("itemCount"))
        }, callback)

    fun playlistItems(token: String, playlistId: String, callback: (Result<List<ZyvoPost>>) -> Unit) =
        request("GET", "/api/me/playlists/$playlistId", token, null, {
            parseItems(it, "items", ::parsePost)
        }, callback)

    fun addToPlaylist(token: String, playlistId: String, postId: String, callback: (Result<Unit>) -> Unit) =
        request(
            "POST",
            "/api/me/playlists/$playlistId/items",
            token,
            JSONObject().put("postId", postId),
            { Unit },
            callback
        )

    fun removeFromPlaylist(token: String, playlistId: String, postId: String, callback: (Result<Unit>) -> Unit) =
        request("DELETE", "/api/me/playlists/$playlistId/items/$postId", token, null, { Unit }, callback)

    fun deletePlaylist(token: String, playlistId: String, callback: (Result<Unit>) -> Unit) =
        request("DELETE", "/api/me/playlists/$playlistId", token, null, { Unit }, callback)

    fun notifications(token: String, callback: (Result<List<ZyvoNotification>>) -> Unit) =
        request(
            "GET",
            "/api/notifications",
            token,
            null,
            { parseItems(it, ::parseNotification) },
            callback
        )

    fun markNotificationsRead(token: String, callback: (Result<Unit>) -> Unit) =
        request("POST", "/api/notifications/read", token, JSONObject(), { Unit }, callback)

    fun createPost(
        token: String,
        text: String,
        type: String,
        mediaUrl: String?,
        category: String? = null,
        subcategory: String? = null,
        title: String? = null,
        thumbnailUrl: String? = null,
        tags: List<String> = emptyList(),
        visibility: String = "public",
        callback: (Result<ZyvoPost>) -> Unit
    ) {
        val body = JSONObject().put("body", text).put("contentType", type)
        if (mediaUrl != null) body.put("mediaUrl", mediaUrl)
        if (category != null) body.put("category", category)
        if (subcategory != null) body.put("subcategory", subcategory)
        if (!title.isNullOrBlank()) body.put("title", title)
        if (thumbnailUrl != null) body.put("thumbnailUrl", thumbnailUrl)
        if (tags.isNotEmpty()) body.put("tags", JSONArray(tags))
        body.put("visibility", visibility)
        request("POST", "/api/posts", token, body, { parsePost(it.getJSONObject("post")) }, callback)
    }

    fun createExternalVideo(
        token: String,
        url: String,
        title: String,
        description: String,
        thumbnailUrl: String?,
        category: String?,
        subcategory: String?,
        tags: List<String>,
        visibility: String,
        callback: (Result<ZyvoPost>) -> Unit
    ) {
        val body = JSONObject()
            .put("url", url)
            .put("title", title)
            .put("body", description)
            .put("tags", JSONArray(tags))
            .put("visibility", visibility)
        if (thumbnailUrl != null) body.put("thumbnailUrl", thumbnailUrl)
        if (category != null) body.put("category", category)
        if (subcategory != null) body.put("subcategory", subcategory)
        request("POST", "/api/videos/external", token, body, { parsePost(it.getJSONObject("post")) }, callback)
    }

    fun uploadMedia(
        context: Context,
        uri: Uri,
        token: String,
        callback: (Result<ZyvoUploadedMedia>) -> Unit
    ) {
        executor.execute {
            val result = try {
                Result.success(uploadMediaRequest(context, uri, token))
            } catch (error: Exception) {
                Result.failure(error)
            }
            mainHandler.post { callback(result) }
        }
    }

    fun uploadMediaFile(
        file: File,
        contentType: String,
        token: String,
        callback: (Result<ZyvoUploadedMedia>) -> Unit
    ) {
        executor.execute {
            val result = try {
                Result.success(uploadFileRequest(file, contentType, token))
            } catch (error: Exception) {
                Result.failure(error)
            }
            mainHandler.post { callback(result) }
        }
    }

    fun setLiked(
        token: String,
        postId: String,
        liked: Boolean,
        callback: (Result<ZyvoPost>) -> Unit
    ) = request(
        if (liked) "POST" else "DELETE",
        "/api/posts/$postId/like",
        token,
        null,
        { parsePost(it.getJSONObject("post")) },
        callback
    )

    fun comments(token: String, postId: String, callback: (Result<List<ZyvoComment>>) -> Unit) =
        request("GET", "/api/posts/$postId/comments", token, null, { parseItems(it, ::parseComment) }, callback)

    fun addComment(
        token: String,
        postId: String,
        text: String,
        callback: (Result<Unit>) -> Unit
    ) = request(
        "POST",
        "/api/posts/$postId/comments",
        token,
        JSONObject().put("body", text),
        { Unit },
        callback
    )

    fun followingCreators(token: String, callback: (Result<List<ZyvoUser>>) -> Unit) =
        request("GET", "/api/me/following", token, null, {
            parseItems(it, "items", ::parseUser)
        }, callback)

    fun setFollowing(
        token: String,
        creatorId: String,
        following: Boolean,
        callback: (Result<Boolean>) -> Unit
    ) = request(
        if (following) "POST" else "DELETE",
        "/api/users/$creatorId/follow",
        token,
        null,
        { it.optBoolean("following") },
        callback
    )

    fun products(token: String, callback: (Result<List<ZyvoProduct>>) -> Unit) =
        request("GET", "/api/market/products", token, null, { parseItems(it, ::parseProduct) }, callback)

    fun createProduct(
        token: String,
        title: String,
        description: String,
        priceMinor: Long,
        callback: (Result<ZyvoProduct>) -> Unit
    ) = request(
        "POST",
        "/api/market/products",
        token,
        JSONObject()
            .put("title", title)
            .put("description", description)
            .put("priceMinor", priceMinor),
        { parseProduct(it.getJSONObject("product")) },
        callback
    )

    fun deleteProduct(token: String, productId: String, callback: (Result<Unit>) -> Unit) =
        request("DELETE", "/api/market/products/$productId", token, null, { Unit }, callback)

    fun addToCart(token: String, productId: String, quantity: Int, callback: (Result<Unit>) -> Unit) =
        request(
            "POST",
            "/api/market/cart",
            token,
            JSONObject().put("productId", productId).put("quantity", quantity),
            { Unit },
            callback
        )

    fun checkout(token: String, productId: String? = null, callback: (Result<ZyvoCheckoutOrder>) -> Unit) =
        request(
            "POST",
            "/api/market/checkout",
            token,
            JSONObject().apply { productId?.let { put("productId", it) } },
            {
                val order = it.getJSONObject("order")
                ZyvoCheckoutOrder(
                    id = order.getString("id"),
                    razorpayOrderId = order.getString("razorpayOrderId"),
                    keyId = order.getString("keyId"),
                    amountMinor = order.getLong("amountMinor"),
                    currency = order.getString("currency")
                )
            },
            callback
        )

    fun verifyCheckout(
        token: String,
        orderId: String,
        paymentId: String,
        razorpayOrderId: String,
        signature: String,
        callback: (Result<ZyvoMarketOrder>) -> Unit
    ) = request(
        "POST",
        "/api/market/orders/$orderId/verify",
        token,
        JSONObject()
            .put("paymentId", paymentId)
            .put("razorpayOrderId", razorpayOrderId)
            .put("signature", signature),
        { parseMarketOrder(it.getJSONObject("order")) },
        callback
    )

    fun marketOrder(token: String, orderId: String, callback: (Result<ZyvoMarketOrder>) -> Unit) =
        request("GET", "/api/market/orders/$orderId", token, null, { parseMarketOrder(it.getJSONObject("order")) }, callback)

    fun cart(token: String, callback: (Result<ZyvoCart>) -> Unit) =
        request("GET", "/api/market/cart", token, null, ::parseCart, callback)

    fun courses(token: String, callback: (Result<List<ZyvoCourse>>) -> Unit) =
        request("GET", "/api/education/courses", token, null, { parseItems(it, ::parseCourse) }, callback)

    fun enroll(token: String, courseId: String, callback: (Result<Unit>) -> Unit) =
        request("POST", "/api/education/courses/$courseId/enroll", token, JSONObject(), { Unit }, callback)

    fun createCourse(
        token: String,
        title: String,
        description: String,
        priceMinor: Long,
        callback: (Result<ZyvoCourse>) -> Unit
    ) = request(
        "POST",
        "/api/education/courses",
        token,
        JSONObject().put("title", title).put("description", description).put("priceMinor", priceMinor),
        { parseCourse(it.getJSONObject("course")) },
        callback
    )

    fun archiveCourse(token: String, courseId: String, callback: (Result<Unit>) -> Unit) =
        request("DELETE", "/api/education/courses/$courseId", token, null, { Unit }, callback)

    fun courseLessons(token: String, courseId: String, callback: (Result<List<ZyvoCourseLesson>>) -> Unit) =
        request("GET", "/api/education/courses/$courseId/lessons", token, null, {
            parseItems(it, "items", ::parseCourseLesson)
        }, callback)

    fun courseProgress(token: String, courseId: String, callback: (Result<ZyvoCourseProgress>) -> Unit) =
        request("GET", "/api/education/courses/$courseId/progress", token, null, {
            val progress = it.getJSONObject("progress")
            ZyvoCourseProgress(
                lessonCount = progress.optInt("lessonCount"),
                completedCount = progress.optInt("completedCount"),
                percentComplete = progress.optInt("percentComplete")
            )
        }, callback)

    fun createCourseLesson(
        token: String,
        courseId: String,
        title: String,
        content: String,
        example: String,
        exercise: String,
        quizQuestion: String,
        quizOptions: List<String>,
        correctOption: Int,
        callback: (Result<ZyvoCourseLesson>) -> Unit
    ) {
        val quiz = JSONArray()
        if (quizQuestion.isNotBlank()) {
            val options = JSONArray()
            quizOptions.forEach(options::put)
            quiz.put(
                JSONObject()
                    .put("question", quizQuestion)
                    .put("options", options)
                    .put("correctOption", correctOption)
            )
        }
        request(
            "POST",
            "/api/education/courses/$courseId/lessons",
            token,
            JSONObject()
                .put("title", title)
                .put("content", content)
                .put("example", example)
                .put("exercise", exercise)
                .put("quiz", quiz),
            { parseCourseLesson(it.getJSONObject("lesson")) },
            callback
        )
    }

    fun deleteCourseLesson(token: String, lessonId: String, callback: (Result<Unit>) -> Unit) =
        request("DELETE", "/api/education/lessons/$lessonId", token, null, { Unit }, callback)

    fun submitLessonProgress(
        token: String,
        lessonId: String,
        answers: Map<String, Int>,
        callback: (Result<ZyvoLessonResult>) -> Unit
    ) {
        val answerObject = JSONObject()
        answers.forEach { (questionId, optionIndex) -> answerObject.put(questionId, optionIndex) }
        request(
            "POST",
            "/api/education/lessons/$lessonId/progress",
            token,
            JSONObject().put("completed", true).put("answers", answerObject),
            { ZyvoLessonResult(it.optInt("scorePercent"), it.optBoolean("passed"), it.optBoolean("completed")) },
            callback
        )
    }

    fun jobs(token: String, callback: (Result<List<ZyvoJob>>) -> Unit) =
        request("GET", "/api/jobs", token, null, { parseItems(it, ::parseJob) }, callback)

    fun savedJobs(token: String, callback: (Result<List<ZyvoJob>>) -> Unit) =
        request("GET", "/api/me/saved-jobs", token, null, { parseItems(it, ::parseJob) }, callback)

    fun myApplications(token: String, callback: (Result<List<ZyvoJob>>) -> Unit) =
        request("GET", "/api/me/applications", token, null, { parseItems(it, ::parseJob) }, callback)

    fun setJobSaved(token: String, jobId: String, saved: Boolean, callback: (Result<Unit>) -> Unit) =
        request(
            if (saved) "POST" else "DELETE",
            "/api/jobs/$jobId/save",
            token,
            null,
            { Unit },
            callback
        )

    fun applyForJob(token: String, jobId: String, coverNote: String, callback: (Result<Unit>) -> Unit) =
        request(
            "POST",
            "/api/jobs/$jobId",
            token,
            JSONObject().put("coverNote", coverNote),
            { Unit },
            callback
        )

    fun createJob(
        token: String,
        title: String,
        company: String,
        location: String,
        description: String,
        employmentType: String,
        callback: (Result<ZyvoJob>) -> Unit
    ) = request(
        "POST",
        "/api/jobs",
        token,
        JSONObject()
            .put("title", title)
            .put("company", company)
            .put("location", location)
            .put("description", description)
            .put("employmentType", employmentType),
        { parseJob(it.getJSONObject("job")) },
        callback
    )

    fun archiveJob(token: String, jobId: String, callback: (Result<Unit>) -> Unit) =
        request("DELETE", "/api/jobs/$jobId", token, null, { Unit }, callback)

    private fun <T> request(
        method: String,
        path: String,
        token: String?,
        body: JSONObject?,
        parse: (JSONObject) -> T,
        callback: (Result<T>) -> Unit
    ) {
        executor.execute {
            val result = try {
                Result.success(performRequest(method, path, token, body, parse))
            } catch (error: Exception) {
                Result.failure(error)
            }
            mainHandler.post { callback(result) }
        }
    }

    private fun uploadMediaRequest(context: Context, uri: Uri, token: String): ZyvoUploadedMedia {
        val resolver = context.contentResolver
        val contentType = resolver.getType(uri)?.substringBefore(';')
            ?: throw ZyvoApiException("The selected file type could not be determined.")
        val fileSize = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
            ?: throw ZyvoApiException("The selected file size could not be read.")
        if (fileSize <= 0L || fileSize > 100L * 1024L * 1024L) {
            throw ZyvoApiException("Choose a media file between 1 byte and 100 MB.")
        }

        val connection = (URL("$baseUrl/api/media").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 60_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", contentType)
            setRequestProperty("Accept", "application/json")
            setFixedLengthStreamingMode(fileSize)
        }
        try {
            val input: InputStream = resolver.openInputStream(uri)
                ?: throw ZyvoApiException("The selected media file could not be opened.")
            input.use { source ->
                connection.outputStream.use { destination -> source.copyTo(destination) }
            }
            val status = connection.responseCode
            val responseStream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseText = responseStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val response = if (responseText.isBlank()) JSONObject() else JSONObject(responseText)
            if (status !in 200..299) {
                val message = response.optJSONObject("error")?.optString("message")
                    ?.takeIf { it.isNotBlank() }
                    ?: "Zyvo server returned HTTP $status."
                throw ZyvoApiException(message)
            }
            return ZyvoUploadedMedia(
                mediaUrl = response.getString("mediaUrl"),
                contentType = response.getString("contentType"),
                sizeBytes = response.getLong("sizeBytes")
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun uploadFileRequest(file: File, contentType: String, token: String): ZyvoUploadedMedia {
        if (!file.isFile || file.length() !in 1..(100L * 1024L * 1024L)) {
            throw ZyvoApiException("The recording is missing or larger than 100 MB.")
        }
        val connection = (URL("$baseUrl/api/media").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 60_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", contentType)
            setRequestProperty("Accept", "application/json")
            setFixedLengthStreamingMode(file.length())
        }
        try {
            file.inputStream().use { source ->
                connection.outputStream.use { destination -> source.copyTo(destination) }
            }
            val status = connection.responseCode
            val responseStream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseText = responseStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val response = if (responseText.isBlank()) JSONObject() else JSONObject(responseText)
            if (status !in 200..299) {
                val message = response.optJSONObject("error")?.optString("message")
                    ?.takeIf { it.isNotBlank() }
                    ?: "Zyvo server returned HTTP $status."
                throw ZyvoApiException(message)
            }
            return ZyvoUploadedMedia(
                mediaUrl = response.getString("mediaUrl"),
                contentType = response.getString("contentType"),
                sizeBytes = response.getLong("sizeBytes")
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun <T> performRequest(
        method: String,
        path: String,
        token: String?,
        body: JSONObject?,
        parse: (JSONObject) -> T
    ): T {
        val connection = (URL("$baseUrl$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 120_000
            setRequestProperty("Accept", "application/json")
            if (token != null) setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }

        try {
            if (body != null) {
                connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body.toString()) }
            }
            val status = connection.responseCode
            val responseStream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseText = responseStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val response = if (responseText.isBlank()) JSONObject() else JSONObject(responseText)
            if (status !in 200..299) {
                val message = response.optJSONObject("error")?.optString("message")
                    ?.takeIf { it.isNotBlank() }
                    ?: "Zyvo server returned HTTP $status."
                throw ZyvoApiException(message)
            }
            return parse(response)
        } finally {
            connection.disconnect()
        }
    }

    private fun parseSession(json: JSONObject): ZyvoSession =
        ZyvoSession(
            user = parseUser(json.getJSONObject("user")),
            token = json.getString("token")
        )

    private fun parseUser(json: JSONObject): ZyvoUser =
        ZyvoUser(
            id = json.getString("id"),
            username = json.getString("username"),
            displayName = json.getString("displayName"),
            bio = json.optString("bio"),
            avatarUrl = json.optString("avatarUrl").takeIf { it.isNotBlank() && it != "null" },
            coverUrl = json.optString("coverUrl").takeIf { it.isNotBlank() && it != "null" },
            websiteUrl = json.optString("websiteUrl")
        )

    private fun parsePost(json: JSONObject): ZyvoPost =
        ZyvoPost(
            id = json.getString("id"),
            contentType = json.getString("contentType"),
            body = json.optString("body"),
            mediaUrl = json.optString("mediaUrl").takeIf { it.isNotBlank() && it != "null" },
            category = json.optString("category").takeIf { it.isNotBlank() && it != "null" },
            subcategory = json.optString("subcategory").takeIf { it.isNotBlank() && it != "null" },
            createdAt = json.getString("createdAt"),
            author = parseUser(json.getJSONObject("author")),
            likeCount = json.optInt("likeCount"),
            commentCount = json.optInt("commentCount"),
            likedByMe = json.optBoolean("likedByMe"),
            savedByMe = json.optBoolean("savedByMe"),
            ownedByMe = json.optBoolean("ownedByMe"),
            followingCreator = json.optBoolean("followingCreator"),
            title = json.optString("title"),
            sourceType = json.optString("sourceType", "upload"),
            externalPlatform = json.optString("externalPlatform").takeIf { it.isNotBlank() && it != "null" },
            externalVideoId = json.optString("externalVideoId").takeIf { it.isNotBlank() && it != "null" },
            externalUrl = json.optString("externalUrl").takeIf { it.isNotBlank() && it != "null" },
            thumbnailUrl = json.optString("thumbnailUrl").takeIf { it.isNotBlank() && it != "null" },
            tags = json.optJSONArray("tags")?.let { array -> List(array.length()) { array.optString(it) } } ?: emptyList(),
            visibility = json.optString("visibility", "public"),
            viewCount = json.optInt("viewCount")
        )

    private fun encodeQueryValue(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun parseComment(json: JSONObject): ZyvoComment =
        ZyvoComment(
            id = json.getString("id"),
            body = json.getString("body"),
            createdAt = json.getString("createdAt"),
            author = parseUser(json.getJSONObject("author"))
        )

    private fun parseNotification(json: JSONObject): ZyvoNotification =
        ZyvoNotification(
            id = json.getString("id"),
            type = json.getString("type"),
            createdAt = json.getString("createdAt"),
            readAt = json.optString("readAt").takeIf { it.isNotBlank() && it != "null" },
            actor = parseUser(json.getJSONObject("actor"))
        )

    private fun parseProduct(json: JSONObject): ZyvoProduct =
        ZyvoProduct(
            id = json.getString("id"),
            title = json.getString("title"),
            description = json.optString("description"),
            priceMinor = json.getLong("priceMinor"),
            currency = json.optString("currency", "INR"),
            imageUrl = json.optString("imageUrl").takeIf { it.isNotBlank() && it != "null" },
            sellerName = json.optJSONObject("seller")?.optString("displayName").orEmpty(),
            ownedByMe = json.optBoolean("ownedByMe")
        )

    private fun parseCourse(json: JSONObject): ZyvoCourse =
        ZyvoCourse(
            id = json.getString("id"),
            title = json.getString("title"),
            description = json.optString("description"),
            mediaUrl = json.optString("mediaUrl").takeIf { it.isNotBlank() && it != "null" },
            creatorName = json.optJSONObject("creator")?.optString("displayName").orEmpty(),
            priceMinor = json.optLong("priceMinor"),
            productId = json.optString("productId").takeIf { it.isNotBlank() && it != "null" },
            enrolledByMe = json.optBoolean("enrolledByMe"),
            ownedByMe = json.optBoolean("ownedByMe"),
            archived = json.optBoolean("archived")
        )

    private fun parseCourseLesson(json: JSONObject): ZyvoCourseLesson {
        val questions = parseItems(json, "questions") { question ->
            val options = question.optJSONArray("options") ?: JSONArray()
            ZyvoQuizQuestion(
                id = question.getString("id"),
                question = question.getString("question"),
                options = List(options.length()) { index -> options.getString(index) },
                explanation = question.optString("explanation").takeIf { it.isNotBlank() && it != "null" }
            )
        }
        return ZyvoCourseLesson(
            id = json.getString("id"),
            title = json.getString("title"),
            content = json.optString("content"),
            example = json.optString("example"),
            exercise = json.optString("exercise"),
            position = json.optInt("position"),
            completed = json.optBoolean("completed"),
            scorePercent = if (json.isNull("scorePercent")) null else json.optInt("scorePercent"),
            questions = questions
        )
    }

    private fun parseJob(json: JSONObject): ZyvoJob =
        ZyvoJob(
            id = json.getString("id"),
            title = json.getString("title"),
            company = json.getString("company"),
            location = json.optString("location"),
            description = json.optString("description"),
            employerName = json.optJSONObject("employer")?.optString("displayName").orEmpty(),
            savedByMe = json.optBoolean("savedByMe"),
            appliedByMe = json.optBoolean("appliedByMe"),
            employmentType = json.optString("employmentType").ifBlank { "full_time" },
            ownedByMe = json.optBoolean("ownedByMe"),
            active = json.optBoolean("active", true)
        )

    private fun parseCart(json: JSONObject): ZyvoCart {
        val items = parseItems(json, "items") { item ->
            ZyvoCartItem(
                productId = item.getString("productId"),
                title = item.getString("title"),
                unitPriceMinor = item.getLong("unitPriceMinor"),
                quantity = item.getInt("quantity")
            )
        }
        return ZyvoCart(items, json.optLong("totalMinor"))
    }

    private fun parseMarketOrder(json: JSONObject) =
        ZyvoMarketOrder(
            id = json.getString("id"),
            status = json.getString("status"),
            amountMinor = json.getLong("amountMinor"),
            currency = json.getString("currency")
        )

    private fun <T> parseItems(json: JSONObject, parser: (JSONObject) -> T): List<T> =
        parseItems(json, "items", parser)

    private fun <T> parseItems(json: JSONObject, key: String, parser: (JSONObject) -> T): List<T> {
        val array: JSONArray = json.getJSONArray(key)
        return List(array.length()) { index -> parser(array.getJSONObject(index)) }
    }
}