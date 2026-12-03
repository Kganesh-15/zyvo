package com.zyvo.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import android.net.Uri
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class QuickLink(
    val title: String,
    val icon: ImageVector,
    val color: Color,
    val page: ZyvoPage,
    val detail: String = ""
)
private data class NavLink(val title: String, val icon: ImageVector, val page: ZyvoPage)

@Composable
internal fun ZyvoTopBar(
    title: String,
    showBack: Boolean,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onNotifications: () -> Unit,
    onProfile: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ZyvoBackground.copy(alpha = 0.96f))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (title == "Home") {
            ZyvoBrandLockup(size = 36.dp, modifier = Modifier.weight(1f))
        } else {
            if (showBack) {
                RoundIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack, Modifier.padding(end = 8.dp))
            } else {
                ZyvoBrandMark(36.dp)
            }
            Text(
                title,
                color = ZyvoTextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).padding(start = 9.dp)
            )
        }
        RoundIcon(Icons.Filled.Search, "Search", onSearch)
        Spacer(Modifier.width(5.dp))
        RoundIcon(Icons.Filled.NotificationsNone, "Notifications", onNotifications)
        Spacer(Modifier.width(5.dp))
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFF2569FF), ZyvoPink)))
                .clickable(onClick = onProfile),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Person, contentDescription = "Profile", tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .size(36.dp)
            .border(BorderStroke(1.dp, ZyvoBorder), CircleShape)
            .clickable(onClick = onClick),
        color = ZyvoPanel,
        shape = CircleShape
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, tint = ZyvoTextPrimary, modifier = Modifier.size(19.dp))
        }
    }
}

@Composable
internal fun ZyvoBottomBar(current: ZyvoPage, onNavigate: (ZyvoPage) -> Unit) {
    val destinations = listOf(
        NavLink("Home", Icons.Filled.Home, ZyvoPage.Home),
        NavLink("Explore", Icons.Filled.Explore, ZyvoPage.Explore),
        NavLink("Watch", Icons.Filled.SmartDisplay, ZyvoPage.Videos),
        NavLink("Profile", Icons.Filled.Person, ZyvoPage.Profile)
    )
    NavigationBar(
        modifier = Modifier.shadow(12.dp).border(BorderStroke(1.dp, ZyvoBorder)),
        containerColor = ZyvoPanel.copy(alpha = 0.96f),
        contentColor = ZyvoTextPrimary,
        tonalElevation = 4.dp
    ) {
        NavigationBarItem(
            selected = current == ZyvoPage.Home,
            onClick = { onNavigate(ZyvoPage.Home) },
            icon = { Icon(destinations[0].icon, contentDescription = "Home") },
            label = { Text("Home", fontSize = 9.sp) },
            colors = bottomItemColors()
        )
        NavigationBarItem(
            selected = current in setOf(ZyvoPage.Explore, ZyvoPage.ExploreCategory, ZyvoPage.Search),
            onClick = { onNavigate(ZyvoPage.Explore) },
            icon = { Icon(destinations[1].icon, contentDescription = "Explore") },
            label = { Text("Explore", fontSize = 9.sp) },
            colors = bottomItemColors()
        )
        NavigationBarItem(
            selected = current == ZyvoPage.Editor,
            onClick = { onNavigate(ZyvoPage.Editor) },
            icon = {
                Surface(shape = CircleShape, color = ZyvoPurple) {
                    Icon(Icons.Filled.Add, contentDescription = "Create", tint = Color.White, modifier = Modifier.padding(7.dp).size(22.dp))
                }
            },
            label = { Text("Create", fontSize = 9.sp) },
            colors = bottomItemColors()
        )
        NavigationBarItem(
            selected = current in setOf(
                ZyvoPage.Videos,
                ZyvoPage.WatchHistory,
                ZyvoPage.Playlists,
                ZyvoPage.CreatorAnalytics
            ),
            onClick = { onNavigate(ZyvoPage.Videos) },
            icon = { Icon(destinations[2].icon, contentDescription = "Watch") },
            label = { Text("Watch", fontSize = 9.sp) },
            colors = bottomItemColors()
        )
        NavigationBarItem(
            selected = current == ZyvoPage.Profile,
            onClick = { onNavigate(ZyvoPage.Profile) },
            icon = { Icon(destinations[3].icon, contentDescription = "Profile") },
            label = { Text("Profile", fontSize = 9.sp) },
            colors = bottomItemColors()
        )
    }
}

@Composable
private fun bottomItemColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = ZyvoBlue,
    selectedTextColor = ZyvoBlue,
    indicatorColor = ZyvoBlue.copy(alpha = 0.12f),
    unselectedIconColor = ZyvoMuted,
    unselectedTextColor = ZyvoMuted
)

@Composable
internal fun WelcomeScreen(modifier: Modifier = Modifier, onGetStarted: () -> Unit, onSignIn: () -> Unit) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFFF9FAFF), Color(0xFFE9EDFF), Color(0xFFF4F6FC))))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ZyvoBrandMark(88.dp)
            Spacer(Modifier.height(18.dp))
            Text("Zyvo", color = ZyvoTextPrimary, fontSize = 44.sp, fontWeight = FontWeight.Black)
            Text("One app. Your whole creative space.", color = ZyvoMuted, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            Text("Create  ·  Learn  ·  Edit  ·  Grow", color = ZyvoTextPrimary, fontSize = 12.sp)
            Spacer(Modifier.height(30.dp))
            Button(
                onClick = onGetStarted,
                colors = ButtonDefaults.buttonColors(containerColor = ZyvoPurple),
                shape = RoundedCornerShape(28.dp),
                contentPadding = PaddingValues(horizontal = 30.dp, vertical = 12.dp)
            ) {
                Text("Get Started  →", color = Color.White, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
            Text("Already here?  Sign in", color = ZyvoMuted, fontSize = 12.sp, modifier = Modifier.clickable(onClick = onSignIn).padding(10.dp))
        }
    }
}

@Composable
internal fun HomeScreen(navigate: (ZyvoPage) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                HeroBanner(
                    eyebrow = "YOUR ALL-IN-ONE CREATIVE & LEARNING HUB",
                    title = "Dream Bigger...\nCreate More!",
                    detail = "Your digital life starts here.",
                    button = "Explore Now",
                    colors = listOf(Color(0xFF4815A8), Color(0xFF1237A8), Color(0xFF0BA5D9)),
                    onClick = { navigate(ZyvoPage.Explore) }
                )
            }
        }
        item {
            SectionHeading("Quick Access", "See All", onClick = { navigate(ZyvoPage.Explore) })
            QuickGrid(
                listOf(
                    QuickLink("ZyvoPlay", Icons.Filled.SmartDisplay, Color(0xFFFF3F66), ZyvoPage.Videos),
                    QuickLink("ZyvoVibe", Icons.Filled.FavoriteBorder, ZyvoPink, ZyvoPage.Social),
                    QuickLink("AI Tools", Icons.Filled.AutoAwesome, ZyvoBlue, ZyvoPage.AiTools),
                    QuickLink("Video Editor", Icons.Filled.Brush, Color(0xFF2DD4A7), ZyvoPage.Editor),
                    QuickLink("Education", Icons.Filled.School, Color(0xFFBB65FF), ZyvoPage.Education),
                    QuickLink("Zyvo Market", Icons.Filled.ShoppingBag, ZyvoGold, ZyvoPage.Shopping)
                ),
                navigate
            )
        }
        item { SectionHeading("Trending for you 🔥", "See All", onClick = { navigate(ZyvoPage.Videos) }) }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MediaCard("Build Your Dream Career", "Skills that open new doors", ZyvoPurple, Icons.Filled.Work) { navigate(ZyvoPage.Jobs) }
                MediaCard("Make something amazing", "Your ideas, your Zyvo Studio", ZyvoBlue, Icons.Filled.AutoAwesome) { navigate(ZyvoPage.Editor) }
            }
        }
    }
}

@Composable
internal fun VideoScreen(navigate: (ZyvoPage) -> Unit) {
    val tabs = listOf("Videos", "Loops", "Shorts", "Live")
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { ChoiceChips(tabs) }
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(270.dp).clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF153C75), Color(0xFF1AB2D2), Color(0xFF7DB848))))
                        .clickable { navigate(ZyvoPage.Social) },
                    contentAlignment = Alignment.Center
                ) {
                    Text("▶", color = Color.White, fontSize = 48.sp)
                    Surface(
                        modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(20.dp)
                    ) { Text("Trending 🔥", color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) }
                    Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
                        Text("Explore the world ✨", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("Travel with ZyvoPlay", color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
                    }
                    Column(Modifier.align(Alignment.CenterEnd).padding(12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        Icon(Icons.Filled.FavoriteBorder, contentDescription = "Like", tint = Color.White)
                        Icon(Icons.Filled.ChatBubbleOutline, contentDescription = "Comment", tint = Color.White)
                        Icon(Icons.Filled.Share, contentDescription = "Share", tint = Color.White)
                    }
                }
            }
        }
        item { SectionHeading("Popular on ZyvoPlay", "View all", onClick = {}) }
        items(listOf("Creative ideas in 60 seconds", "A day in the mountains", "Learn a new skill today")) { title ->
            MediaCard(title, "Zyvo creator  ·  Just now", ZyvoBlue, Icons.Filled.PlayArrow) { }
        }
    }
}

@Composable
internal fun SocialScreen(navigate: (ZyvoPage) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(listOf("Your story", "Aarav", "Maya", "Rohan", "Nila")) { name ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier.size(58.dp).clip(CircleShape)
                                .background(Brush.linearGradient(listOf(ZyvoPurple, ZyvoPink, ZyvoBlue))),
                            contentAlignment = Alignment.Center
                        ) { Icon(Icons.Filled.Person, contentDescription = name, tint = Color.White, modifier = Modifier.size(29.dp)) }
                        Text(name, color = ZyvoMuted, fontSize = 10.sp, modifier = Modifier.padding(top = 5.dp))
                    }
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SectionHeading("Your ZyvoVibe", "Share a moment", onClick = { navigate(ZyvoPage.Editor) })
                SocialPost("Zyvo creator", "Little moments, big memories ✨", Color(0xFF743BE8))
                SocialPost("Travel with Maya", "Found a place that feels like a dream.", Color(0xFF168DA7))
            }
        }
    }
}

@Composable
internal fun AiToolsScreen(navigate: (ZyvoPage) -> Unit) {
    val tools = listOf(
        QuickLink("Image creator", Icons.Filled.Image, ZyvoPurple, ZyvoPage.Editor),
        QuickLink("Text to story", Icons.Filled.AutoStories, ZyvoBlue, ZyvoPage.Editor),
        QuickLink("AI chat", Icons.Filled.ChatBubbleOutline, ZyvoPink, ZyvoPage.Editor),
        QuickLink("Video maker", Icons.Filled.SmartDisplay, Color(0xFF34D399), ZyvoPage.Editor),
        QuickLink("Music helper", Icons.Filled.LibraryMusic, ZyvoGold, ZyvoPage.Music),
        QuickLink("Prompt helper", Icons.Filled.AutoAwesome, Color(0xFF65A8FF), ZyvoPage.Editor)
    )
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                HeroBanner("SMART TOOLS. SUPER CREATIVITY.", "Turn your ideas\ninto reality ✨", "Explore creative AI tools", "Try Now", listOf(ZyvoPurple, Color(0xFF3B43E8), ZyvoBlue)) { navigate(ZyvoPage.Editor) }
            }
        }
        item { SectionHeading("AI Tools Hub", "Pick a tool to begin", onClick = {}) }
        item { QuickGrid(tools, navigate) }
    }
}

@Composable
internal fun EditorScreen(navigate: (ZyvoPage) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                SectionHeading("Zyvo Studio", "Create videos, art and stories", onClick = {})
                Box(
                    modifier = Modifier.fillMaxWidth().height(205.dp).clip(RoundedCornerShape(20.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFFED9F62), Color(0xFF9A5A9F), Color(0xFF245D9B)))),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Filled.PlayArrow, contentDescription = "Preview", tint = Color.White, modifier = Modifier.size(54.dp)) }
                Text("00:00  ━━━━━━━●━━━━━━━━  00:30", color = ZyvoMuted, fontSize = 11.sp, modifier = Modifier.padding(vertical = 10.dp))
                Box(Modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF263B67))) {
                    Text("  Video track  ·  ·  ·  ·  ·  ·  ·  ·", color = Color.White, fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterStart))
                }
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(30.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF165D57))) {
                    Text("  Audio track  ·  ·  ·  ·  ·  ·  ·", color = Color.White, fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterStart))
                }
            }
        }
        item { SectionHeading("Editing tools", "Your creative toolkit", onClick = {}) }
        item {
            QuickGrid(
                listOf(
                    QuickLink("Media", Icons.Filled.VideoLibrary, ZyvoBlue, ZyvoPage.Videos),
                    QuickLink("Music", Icons.Filled.LibraryMusic, ZyvoPink, ZyvoPage.Music),
                    QuickLink("Text", Icons.Filled.AutoStories, ZyvoGold, ZyvoPage.Editor),
                    QuickLink("Effects", Icons.Filled.AutoAwesome, ZyvoPurple, ZyvoPage.Editor),
                    QuickLink("AI image", Icons.Filled.Image, ZyvoBlue, ZyvoPage.AiTools),
                    QuickLink("Record", Icons.Filled.Mic, Color(0xFF35D49B), ZyvoPage.Music)
                ),
                navigate
            )
        }
    }
}

@Composable
internal fun MusicScreen(navigate: (ZyvoPage) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                HeroBanner("MAKE YOUR OWN SOUND", "Music Studio", "Record, mix and shape your next track.", "Open Studio", listOf(Color(0xFF8E2DE2), Color(0xFF4A00E0), Color(0xFF00A6A6))) { navigate(ZyvoPage.Editor) }
            }
        }
        item { SectionHeading("Start creating", "Your sound, your way", onClick = {}) }
        item {
            QuickGrid(
                listOf(
                    QuickLink("Record voice", Icons.Filled.Mic, ZyvoPink, ZyvoPage.Editor),
                    QuickLink("Add a track", Icons.Filled.LibraryMusic, ZyvoBlue, ZyvoPage.Editor),
                    QuickLink("Sound effects", Icons.Filled.AutoAwesome, ZyvoGold, ZyvoPage.Editor),
                    QuickLink("My projects", Icons.Filled.VideoLibrary, ZyvoPurple, ZyvoPage.Library)
                ),
                navigate
            )
        }
    }
}

@Composable
internal fun EducationScreen(navigate: (ZyvoPage) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                HeroBanner("LEARN SOMETHING NEW", "Grow at your\nown pace.", "Courses, tutorials and brain games.", "Browse Courses", listOf(Color(0xFF1263AA), Color(0xFF4F46C9), ZyvoPurple)) { }
                Spacer(Modifier.height(14.dp))
                ChoiceChips(listOf("Courses", "Tutorials", "Brain games"))
            }
        }
        item { SectionHeading("Popular courses", "See All", onClick = {}) }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MediaCard("Web Development", "Build your first website · Beginner", ZyvoBlue) {}
                MediaCard("Python Programming", "Learn by making small projects", ZyvoPurple) {}
                MediaCard("Digital Marketing", "Create a plan and grow an audience", ZyvoPink) {}
            }
        }
    }
}

@Composable
internal fun JobsScreen(navigate: (ZyvoPage) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                HeroBanner("YOUR NEXT CHAPTER STARTS HERE", "Find your\ndream job.", "Explore roles and career resources.", "Explore Jobs", listOf(Color(0xFF1263AA), Color(0xFF176DCC), ZyvoPurple)) {}
                Spacer(Modifier.height(14.dp))
                ChoiceChips(listOf("All Jobs", "Remote", "Internship", "Freshers"))
            }
        }
        item { SectionHeading("Recommended for you", "See All", onClick = {}) }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MediaCard("Full Stack Developer", "Remote  ·  Entry level", ZyvoBlue) {}
                MediaCard("Frontend Developer", "Hybrid  ·  Junior", ZyvoPurple) {}
                MediaCard("Digital Content Creator", "Remote  ·  Flexible", ZyvoPink) {}
            }
        }
    }
}

@Composable
internal fun ShoppingScreen(navigate: (ZyvoPage) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SearchBarHint("Search products on Zyvo...")
            SectionHeading("Zyvo Market", "Discover picks from creators", onClick = {})
        }
        item {
            QuickGrid(
                listOf(
                    QuickLink("Creator picks", Icons.Filled.AutoAwesome, ZyvoPurple, ZyvoPage.Shopping),
                    QuickLink("Electronics", Icons.Filled.Tune, ZyvoBlue, ZyvoPage.Shopping),
                    QuickLink("Books", Icons.Filled.AutoStories, ZyvoGold, ZyvoPage.Shopping),
                    QuickLink("Art & design", Icons.Filled.Brush, ZyvoPink, ZyvoPage.Shopping)
                ),
                navigate
            )
        }
        item { SectionHeading("Featured finds", "Browse all", onClick = {}) }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MediaCard("Creator Starter Kit", "Curated tools for your next project", ZyvoPurple) {}
                MediaCard("Learn & Make Bundle", "Books and resources for curious minds", ZyvoBlue) {}
            }
        }
    }
}

@Composable
internal fun ProfileScreen(
    navigate: (ZyvoPage) -> Unit,
    user: ZyvoUser?,
    api: ZyvoApiClient,
    token: String,
    signingOut: Boolean,
    signOutError: String?,
    onProfileUpdated: (ZyvoUser) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    var editingProfile by remember { mutableStateOf(false) }
    var displayName by remember(user?.id) { mutableStateOf(user?.displayName.orEmpty()) }
    var bio by remember(user?.id) { mutableStateOf(user?.bio.orEmpty()) }
    var websiteUrl by remember(user?.id) { mutableStateOf(user?.websiteUrl.orEmpty()) }
    var savingProfile by remember { mutableStateOf(false) }
    var profileMessage by remember { mutableStateOf<String?>(null) }
    var profileSummary by remember { mutableStateOf<ZyvoProfileSummary?>(null) }
    var summaryLoading by remember { mutableStateOf(true) }
    var summaryError by remember { mutableStateOf<String?>(null) }
    var avatarUploading by remember { mutableStateOf(false) }
    var coverUploading by remember { mutableStateOf(false) }

    fun refreshSummary() {
        summaryLoading = true
        summaryError = null
        api.profileSummary(token) { result ->
            result.fold(
                onSuccess = { profileSummary = it; summaryLoading = false },
                onFailure = {
                    summaryError = it.message ?: "Profile dashboard could not be loaded."
                    summaryLoading = false
                }
            )
        }
    }

    LaunchedEffect(user?.displayName, user?.bio, user?.websiteUrl) {
        displayName = user?.displayName.orEmpty()
        bio = user?.bio.orEmpty()
        websiteUrl = user?.websiteUrl.orEmpty()
    }
    LaunchedEffect(token) { refreshSummary() }
    fun uploadProfileImage(uri: Uri, isCover: Boolean) {
        val contentType = context.contentResolver.getType(uri)?.substringBefore(';').orEmpty()
        if (!contentType.startsWith("image/")) {
            profileMessage = "Choose an image file."
            return
        }
        if (isCover) coverUploading = true else avatarUploading = true
        api.uploadMedia(context, uri, token) { uploadResult ->
            uploadResult.fold(
                onSuccess = { media ->
                    api.updateProfile(
                        token,
                        user?.displayName.orEmpty(),
                        user?.bio.orEmpty(),
                        avatarUrl = if (isCover) null else media.mediaUrl,
                        coverUrl = if (isCover) media.mediaUrl else null
                    ) { profileResult ->
                        profileResult.fold(
                            onSuccess = {
                                onProfileUpdated(it)
                                profileMessage = if (isCover) "Cover photo updated." else "Profile photo updated."
                                if (isCover) coverUploading = false else avatarUploading = false
                            },
                            onFailure = {
                                profileMessage = it.message ?: "Profile photo could not be saved."
                                if (isCover) coverUploading = false else avatarUploading = false
                            }
                        )
                    }
                },
                onFailure = {
                    profileMessage = it.message ?: "Profile photo could not be uploaded."
                    if (isCover) coverUploading = false else avatarUploading = false
                }
            )
        }
    }
    fun clearProfileImage(isCover: Boolean) {
        if (isCover) coverUploading = true else avatarUploading = true
        api.updateProfile(
            token,
            user?.displayName.orEmpty(),
            user?.bio.orEmpty(),
            clearAvatar = !isCover,
            clearCover = isCover
        ) { result ->
            result.fold(
                onSuccess = {
                    onProfileUpdated(it)
                    profileMessage = if (isCover) "Cover photo removed." else "Profile photo removed."
                    if (isCover) coverUploading = false else avatarUploading = false
                },
                onFailure = {
                    profileMessage = it.message ?: "Profile photo could not be removed."
                    if (isCover) coverUploading = false else avatarUploading = false
                }
            )
        }
    }
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { uploadProfileImage(it, false) }
    }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { uploadProfileImage(it, true) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = ZyvoPanel,
                    border = BorderStroke(1.dp, ZyvoBorder),
                    shadowElevation = 6.dp
                ) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        val coverUrl = user?.coverUrl
                        if (!coverUrl.isNullOrBlank()) {
                            ZyvoImagePreview(
                                coverUrl,
                                "Profile cover photo",
                                Modifier.fillMaxWidth().height(136.dp).clip(RoundedCornerShape(16.dp))
                            )
                        } else {
                            Box(
                                Modifier.fillMaxWidth().height(88.dp).clip(RoundedCornerShape(16.dp))
                                    .background(Brush.linearGradient(listOf(ZyvoBlue, ZyvoPurple, ZyvoPink)))
                            )
                        }
                        TextButton(
                            enabled = !coverUploading,
                            onClick = { coverPicker.launch(arrayOf("image/*")) }
                        ) { Text(if (coverUploading) "Uploading cover..." else "Change cover photo") }
                        if (!coverUrl.isNullOrBlank()) {
                            TextButton(
                                enabled = !coverUploading,
                                onClick = { clearProfileImage(true) }
                            ) { Text("Remove cover photo") }
                        }
                        Box(
                            Modifier.size(76.dp).clip(CircleShape)
                                .background(Brush.linearGradient(listOf(ZyvoBlue, ZyvoPurple, ZyvoPink))),
                            contentAlignment = Alignment.Center
                        ) {
                            val avatarUrl = user?.avatarUrl
                            if (!avatarUrl.isNullOrBlank()) {
                                ZyvoImagePreview(avatarUrl, "Profile photo", Modifier.fillMaxSize())
                            } else {
                                Text(
                                    user?.displayName?.firstOrNull()?.uppercase() ?: "Z",
                                    color = Color.White,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 30.sp
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(user?.displayName ?: "Your Zyvo profile", color = ZyvoTextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("@${user?.username.orEmpty()}", color = ZyvoMuted, fontSize = 12.sp)
                        val profileWebsite = user?.websiteUrl.orEmpty()
                        if (profileWebsite.isNotBlank()) {
                            Text(
                                profileWebsite,
                                color = ZyvoBlue,
                                fontSize = 12.sp,
                                modifier = Modifier.clickable {
                                    context.startActivity(
                                        android.content.Intent(
                                            android.content.Intent.ACTION_VIEW,
                                            Uri.parse(profileWebsite)
                                        )
                                    )
                                }
                            )
                        }
                        TextButton(
                            enabled = !avatarUploading,
                            onClick = { avatarPicker.launch(arrayOf("image/*")) }
                        ) { Text(if (avatarUploading) "Uploading photo..." else "Change profile photo") }
                        if (!user?.avatarUrl.isNullOrBlank()) {
                            TextButton(
                                enabled = !avatarUploading,
                                onClick = { clearProfileImage(false) }
                            ) { Text("Remove profile photo") }
                        }
                        if (!user?.bio.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(user?.bio.orEmpty(), color = ZyvoMuted, fontSize = 12.sp)
                        }
                        Button(
                            onClick = {
                                profileMessage = null
                                editingProfile = true
                            },
                            modifier = Modifier.padding(top = 10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ZyvoPanelLight)
                        ) { Text("Edit profile", color = ZyvoTextPrimary) }
                        profileMessage?.let { Text(it, color = ZyvoBlue, fontSize = 12.sp) }
                    }
                }
            }
        }
        if (summaryLoading) item {
            CircularProgressIndicator(
                color = ZyvoBlue,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        summaryError?.let { error ->
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(error, color = Color(0xFFFF7C8B), fontSize = 12.sp)
                    TextButton(onClick = ::refreshSummary) { Text("Retry") }
                }
            }
        }
        profileSummary?.let { summary ->
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProfileMetric("Followers", summary.followers, Modifier.weight(1f))
                        ProfileMetric("Following", summary.following, Modifier.weight(1f))
                        ProfileMetric("Posts", summary.posts, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProfileMetric("Videos", summary.videos, Modifier.weight(1f))
                        ProfileMetric("Tracks", summary.tracks, Modifier.weight(1f))
                        ProfileMetric("Playlists", summary.playlists, Modifier.weight(1f))
                    }
                    Surface(
                        color = ZyvoPanel,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, ZyvoBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("Creator & learner dashboard", color = ZyvoTextPrimary, fontWeight = FontWeight.SemiBold)
                            Text("${summary.totalViews} video views · ${summary.uniqueViewers} viewers", color = ZyvoMuted, fontSize = 12.sp)
                            Text(
                                "${summary.coursesCreated} courses created · ${summary.coursesEnrolled} courses joined",
                                color = ZyvoMuted,
                                fontSize = 12.sp
                            )
                            Text(
                                "${summary.applications} job applications · ${summary.savedItems} saved items",
                                color = ZyvoMuted,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
        item { SectionHeading("Your space", "Personal dashboard", onClick = {}) }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MenuRow("My Activity", "Videos, projects, downloads", Icons.Filled.AutoStories) { navigate(ZyvoPage.Library) }
                MenuRow("My Projects", "Continue creating", Icons.Filled.Brush) { navigate(ZyvoPage.Editor) }
                MenuRow("Saved items", "Your collections", Icons.Filled.BookmarkBorder) { navigate(ZyvoPage.Library) }
                MenuRow("My courses", "Learning progress", Icons.Filled.School) { navigate(ZyvoPage.Education) }
                MenuRow("Workspace", "Manage your uploads", Icons.Filled.VideoLibrary) { navigate(ZyvoPage.Workspace) }
                MenuRow("Zyvo Office Lite", "Local docs, CSV sheets, and slides", Icons.Filled.AutoStories) { navigate(ZyvoPage.Office) }
                MenuRow("About the Developer", "Meet the person behind Zyvo", Icons.Filled.Person) { navigate(ZyvoPage.AboutDeveloper) }
                MenuRow("Subscriptions", "Creators you follow", Icons.Filled.Person) { navigate(ZyvoPage.Subscriptions) }
                MenuRow("Careers", "Saved jobs and applications", Icons.Filled.Work) { navigate(ZyvoPage.Jobs) }
                MenuRow("Settings", "Account and preferences", Icons.Filled.Settings) { navigate(ZyvoPage.More) }
                if (!signOutError.isNullOrBlank()) {
                    Text(signOutError, color = Color(0xFFFF7C8B), fontSize = 12.sp)
                }
                Button(
                    onClick = onSignOut,
                    enabled = !signingOut,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ZyvoPanelLight,
                        contentColor = ZyvoTextPrimary
                    )
                ) {
                    if (signingOut) {
                        CircularProgressIndicator(color = ZyvoPurple, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    } else {
                        Text("Sign out", color = ZyvoTextPrimary)
                    }
                }

                if (editingProfile) {
                    AlertDialog(
                        onDismissRequest = { if (!savingProfile) editingProfile = false },
                        title = { Text("Edit profile") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                ZyvoField(displayName, { displayName = it.take(60) }, "Display name", singleLine = true)
                                ZyvoField(bio, { bio = it.take(500) }, "Bio", minLines = 3)
                                ZyvoField(websiteUrl, { websiteUrl = it.take(200) }, "HTTPS website link", singleLine = true)
                            }
                        },
                        confirmButton = {
                            TextButton(
                                enabled = !savingProfile && displayName.isNotBlank(),
                                onClick = {
                                    savingProfile = true
                                    api.updateProfile(
                                        token,
                                        displayName.trim(),
                                        bio,
                                        websiteUrl = websiteUrl.trim()
                                    ) { result ->
                                        result.fold(
                                            onSuccess = {
                                                onProfileUpdated(it)
                                                profileMessage = "Profile updated."
                                                editingProfile = false
                                                savingProfile = false
                                            },
                                            onFailure = {
                                                profileMessage = it.message ?: "Profile could not be updated."
                                                savingProfile = false
                                            }
                                        )
                                    }
                                }
                            ) { Text(if (savingProfile) "Saving..." else "Save") }
                        },
                        dismissButton = {
                            TextButton(onClick = { if (!savingProfile) editingProfile = false }) { Text("Cancel") }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileMetric(label: String, value: Int, modifier: Modifier = Modifier) {
    Surface(
        color = ZyvoPanel,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, ZyvoBorder),
        modifier = modifier
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 12.dp)) {
            Text(value.toString(), color = ZyvoTextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(label, color = ZyvoMuted, fontSize = 10.sp, maxLines = 1)
        }
    }
}

@Composable
internal fun MoreScreen(
    navigate: (ZyvoPage) -> Unit,
    nightMode: Boolean,
    onNightModeChanged: (Boolean) -> Unit
) {
    val options = listOf(
        NavLink("Downloads", Icons.Filled.VideoLibrary, ZyvoPage.Library),
        NavLink("Workspace", Icons.Filled.VideoLibrary, ZyvoPage.Workspace),
        NavLink("Saved items", Icons.Filled.BookmarkBorder, ZyvoPage.Library),
        NavLink("Notifications", Icons.Filled.NotificationsNone, ZyvoPage.Notifications),
        NavLink("Watch", Icons.Filled.SmartDisplay, ZyvoPage.Videos),
        NavLink("Watch history", Icons.Filled.AutoStories, ZyvoPage.WatchHistory),
        NavLink("Playlists", Icons.Filled.VideoLibrary, ZyvoPage.Playlists),
        NavLink("Creator analytics", Icons.Filled.Tune, ZyvoPage.CreatorAnalytics),
        NavLink("Subscriptions", Icons.Filled.Person, ZyvoPage.Subscriptions),
        NavLink("Music", Icons.Filled.LibraryMusic, ZyvoPage.Music),
        NavLink("Zyvo Office Lite", Icons.Filled.AutoStories, ZyvoPage.Office),
        NavLink("Create", Icons.Filled.Brush, ZyvoPage.Editor),
        NavLink("Learn Space", Icons.Filled.School, ZyvoPage.Education),
        NavLink("Community", Icons.Filled.FavoriteBorder, ZyvoPage.Social),
        NavLink("Careers", Icons.Filled.Work, ZyvoPage.Jobs),
        NavLink("Zyvo Market", Icons.Filled.ShoppingBag, ZyvoPage.Shopping),
        NavLink("AI Studio", Icons.Filled.AutoAwesome, ZyvoPage.AiTools),
        NavLink("About the Developer", Icons.Filled.Person, ZyvoPage.AboutDeveloper)
    )
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item { SectionHeading("More from Zyvo", "Your account and app settings", onClick = {}) }
        item {
            Surface(
                modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                color = ZyvoPanel,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, ZyvoBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Night mode", color = ZyvoTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        Text("Switch between light and graphite themes", color = ZyvoMuted, fontSize = 10.sp)
                    }
                    Switch(checked = nightMode, onCheckedChange = onNightModeChanged)
                }
            }
        }
        items(options) { option -> MenuRow(option.title, "", option.icon) { navigate(option.page) } }
        item { FeatureButton("Explore all sections", Icons.Filled.Explore) { navigate(ZyvoPage.Explore) } }
    }
}

@Composable
internal fun ZyvoDeveloperScreen() {
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = ZyvoPanel,
                border = BorderStroke(1.dp, ZyvoBorder),
                shadowElevation = 5.dp
            ) {
                Column(
                    Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.size(82.dp).clip(CircleShape)
                            .background(Brush.linearGradient(listOf(ZyvoBlue, ZyvoPurple, ZyvoPink))),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("GK", color = Color.White, fontWeight = FontWeight.Black, fontSize = 28.sp)
                    }
                    Text("Ganesh K.", color = ZyvoTextPrimary, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    Text("M.Sc. Computer Science · SVU", color = ZyvoBlue, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "An aspiring software developer focused on building innovative web applications, mobile applications, AI-powered platforms and complete digital ecosystems.",
                        color = ZyvoMuted,
                        fontSize = 14.sp,
                        lineHeight = 21.sp
                    )
                }
            }
        }
        item {
            DeveloperInfoCard(
                title = "Featured projects",
                detail = "Zyvo · PlotCraft AI 15 · craftz15"
            )
        }
        item {
            DeveloperInfoCard(
                title = "Core interests",
                detail = "Software Development · Full-Stack Development · Artificial Intelligence · Mobile Applications · UI/UX Design"
            )
        }
    }
}

@Composable
private fun DeveloperInfoCard(title: String, detail: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = ZyvoPanel,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, ZyvoBorder)
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, color = ZyvoTextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(detail, color = ZyvoMuted, fontSize = 13.sp, lineHeight = 20.sp)
        }
    }
}

@Composable
private fun HeroBanner(
    eyebrow: String,
    title: String,
    detail: String,
    button: String,
    colors: List<Color>,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(colors))
            .clickable(onClick = onClick)
            .padding(17.dp)
    ) {
        Text(eyebrow, color = Color.White.copy(alpha = 0.8f), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Spacer(Modifier.height(8.dp))
        Text(title, color = Color.White, fontSize = 23.sp, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(5.dp))
        Text(detail, color = Color.White.copy(alpha = 0.86f), fontSize = 11.sp)
        Spacer(Modifier.height(13.dp))
        Surface(shape = RoundedCornerShape(22.dp), color = Color.White.copy(alpha = 0.18f)) {
            Text(button, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun SectionHeading(title: String, action: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = ZyvoTextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action.isNotBlank()) {
            Text(action, color = ZyvoBlue, fontSize = 10.sp, modifier = Modifier.clickable(onClick = onClick).padding(5.dp))
        }
    }
}

@Composable
private fun QuickGrid(items: List<QuickLink>, navigate: (ZyvoPage) -> Unit) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        items.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                row.forEach { item ->
                    QuickAccessCard(item, Modifier.weight(1f)) { navigate(item.page) }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun QuickAccessCard(link: QuickLink, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .border(BorderStroke(1.dp, ZyvoBorder), RoundedCornerShape(16.dp))
            .shadow(4.dp, RoundedCornerShape(16.dp))
            .background(ZyvoPanel)
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp, horizontal = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(link.icon, contentDescription = null, tint = link.color, modifier = Modifier.size(24.dp))
        Text(link.title, color = ZyvoTextPrimary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CategoryCard(link: QuickLink, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .height(112.dp)
            .clip(RoundedCornerShape(18.dp))
            .border(BorderStroke(1.dp, ZyvoBorder), RoundedCornerShape(18.dp))
            .shadow(4.dp, RoundedCornerShape(18.dp))
            .background(ZyvoPanel)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Icon(link.icon, contentDescription = null, tint = link.color, modifier = Modifier.size(25.dp))
        Column {
            Text(link.title, color = ZyvoTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(link.detail, color = ZyvoMuted, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun MediaCard(title: String, detail: String, accent: Color, icon: ImageVector = Icons.Filled.PlayArrow, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(BorderStroke(1.dp, ZyvoBorder), RoundedCornerShape(16.dp))
            .shadow(3.dp, RoundedCornerShape(16.dp))
            .background(ZyvoPanel)
            .clickable(onClick = onClick)
            .padding(11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(58.dp).clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(listOf(accent, ZyvoPanelLight))),
            contentAlignment = Alignment.Center
        ) { Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(25.dp)) }
        Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
            Text(title, color = ZyvoTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(detail, color = ZyvoMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = "Open", tint = ZyvoMuted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SearchBarHint(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(13.dp)).background(ZyvoPanel).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = ZyvoMuted, modifier = Modifier.size(18.dp))
        Text(text, color = ZyvoMuted, fontSize = 11.sp, modifier = Modifier.weight(1f).padding(start = 9.dp))
        Icon(Icons.Filled.Tune, contentDescription = "Filters", tint = ZyvoMuted, modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun ChoiceChips(labels: List<String>) {
    var selected by remember(labels) { mutableIntStateOf(0) }
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(labels.size) { index ->
            val active = selected == index
            Surface(
                modifier = Modifier.clickable { selected = index },
                shape = RoundedCornerShape(24.dp),
                color = if (active) ZyvoPurple else ZyvoPanel
            ) {
                Text(
                    labels[index],
                    color = if (active) Color.White else ZyvoTextPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun SocialPost(author: String, caption: String, accent: Color) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .border(BorderStroke(1.dp, ZyvoBorder), RoundedCornerShape(18.dp))
            .background(ZyvoPanel).padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(Brush.linearGradient(listOf(accent, ZyvoPink))), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Person, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
            Text(author, color = ZyvoTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 9.dp))
            Text("Follow", color = ZyvoBlue, fontSize = 10.sp)
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(13.dp)).background(Brush.linearGradient(listOf(accent, Color(0xFF121D42)))), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Image, contentDescription = "Post image", tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(42.dp))
        }
        Text(caption, color = ZyvoTextPrimary, fontSize = 11.sp, modifier = Modifier.padding(top = 9.dp))
        Row(Modifier.padding(top = 9.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Icon(Icons.Filled.FavoriteBorder, contentDescription = "Like", tint = ZyvoMuted, modifier = Modifier.size(18.dp))
            Icon(Icons.Filled.ChatBubbleOutline, contentDescription = "Comment", tint = ZyvoMuted, modifier = Modifier.size(18.dp))
            Icon(Icons.Filled.Share, contentDescription = "Share", tint = ZyvoMuted, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun MoreLinkCard(onClick: () -> Unit) {
    Row(
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(15.dp))
            .background(ZyvoPanel).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Menu, contentDescription = null, tint = ZyvoBlue)
        Text("More categories", color = ZyvoTextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f).padding(start = 10.dp))
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = ZyvoMuted)
    }
}

@Composable
private fun MenuRow(title: String, detail: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ZyvoPanel)
            .clickable(onClick = onClick).padding(13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = ZyvoPurple, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(title, color = ZyvoTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            if (detail.isNotBlank()) Text(detail, color = ZyvoMuted, fontSize = 10.sp)
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = "Open", tint = ZyvoMuted, modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun EmptyStateCard(title: String, detail: String, icon: ImageVector) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(ZyvoPanel).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = null, tint = ZyvoPurple, modifier = Modifier.size(32.dp))
        Text(title, color = ZyvoTextPrimary, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
        Text(detail, color = ZyvoMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 5.dp))
    }
}

@Composable
private fun FeatureButton(text: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(Brush.horizontalGradient(listOf(ZyvoPurple, ZyvoBlue))).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
        Text(text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = ZyvoTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text(label, color = ZyvoMuted, fontSize = 10.sp)
    }
}
