package com.zyvo.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun ZyvoExploreHubScreen(
    onOpenCategory: (ZyvoCategory) -> Unit,
    onSearch: () -> Unit,
    onWatch: () -> Unit,
    onCreate: () -> Unit,
    onMore: () -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 136.dp),
        modifier = Modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            ZyvoSearchField(
                value = "",
                onValueChange = {},
                placeholder = "Search videos, posts and creators",
                onClick = onSearch,
                readOnly = true,
                horizontalPadding = 0.dp
            )
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Explore interests", color = ZyvoTextPrimary, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Choose a category to browse creator posts, videos and the latest uploads.",
                    color = ZyvoMuted,
                    fontSize = 12.sp
                )
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ExploreShortcut("Watch", "Creator-uploaded videos", Icons.Filled.SmartDisplay, ZyvoBlue, onWatch, Modifier.weight(1f))
                ExploreShortcut("Create", "Share a post or video", Icons.Filled.Add, ZyvoPurple, onCreate, Modifier.weight(1f))
            }
        }
        items(zyvoCategories, key = { it.slug }) { category ->
            CategoryBrowseCard(category, Modifier.fillMaxWidth()) { onOpenCategory(category) }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(ZyvoPanel)
                    .clickable(onClick = onMore)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("More Zyvo sections", color = ZyvoTextPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("Open", color = ZyvoBlue, fontSize = 12.sp)
            }
        }
    }
}

@Composable
internal fun ZyvoExploreCategoryScreen(
    api: ZyvoApiClient,
    token: String,
    category: ZyvoCategory,
    onOpenCategory: (ZyvoCategory) -> Unit,
    onCreate: () -> Unit
) {
    var selectedSubcategory by remember(category.slug) { mutableStateOf<String?>(null) }
    var searchQuery by remember(category.slug) { mutableStateOf("") }
    var selectedType by remember(category.slug) { mutableStateOf("All") }
    var selectedSort by remember(category.slug) { mutableStateOf("Trending") }
    val related = category.relatedSlugs.mapNotNull(::findZyvoCategory)

    Column(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground).padding(top = 4.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(category.title, color = ZyvoTextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                "Creator-uploaded content in ${category.title}. Use filters to find what you want.",
                color = ZyvoMuted,
                fontSize = 12.sp
            )
            ZyvoSearchField(
                value = searchQuery,
                onValueChange = { searchQuery = it.take(100) },
                placeholder = "Search in ${category.title}"
            )
            Text("Subcategories", color = ZyvoTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            FilterChipRow(
                options = listOf("All") + category.subcategories.map(category::subcategoryTitle),
                selected = selectedSubcategory?.let(category::subcategoryTitle) ?: "All",
                onSelected = { label ->
                    selectedSubcategory = if (label == "All") null else category.subcategories.firstOrNull {
                        category.subcategoryTitle(it) == label
                    }
                }
            )
            FilterChipRow(
                options = listOf("All", "Videos", "Posts", "Music"),
                selected = selectedType,
                onSelected = { selectedType = it }
            )
            FilterChipRow(
                options = listOf("Trending", "Latest"),
                selected = selectedSort,
                onSelected = { selectedSort = it }
            )
            if (related.isNotEmpty()) {
                Text("Related categories", color = ZyvoTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(related, key = { it.slug }) { relatedCategory ->
                        FilterChip(
                            title = relatedCategory.title,
                            selected = false,
                            accent = relatedCategory.accent,
                            onClick = { onOpenCategory(relatedCategory) }
                        )
                    }
                }
            }
            Button(
                onClick = onCreate,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = ZyvoPurple),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Share in ${category.title}")
            }
            Text(
                if (selectedSort == "Trending") "Trending creator posts" else "Latest uploads",
                color = ZyvoTextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
        ZyvoFeedScreen(
            api = api,
            token = token,
            contentType = when (selectedType) {
                "Videos" -> "video"
                "Posts" -> "post"
                "Music" -> "audio"
                else -> null
            },
            allowTextPosts = false,
            modifier = Modifier.weight(1f),
            category = category.slug,
            subcategory = selectedSubcategory,
            searchQuery = searchQuery,
            sort = selectedSort.lowercase()
        )
    }
}

@Composable
internal fun ZyvoSearchScreen(api: ZyvoApiClient, token: String) {
    var query by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf("All") }
    var selectedSort by remember { mutableStateOf("Latest") }

    Column(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground).padding(top = 4.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ZyvoSearchField(
                value = query,
                onValueChange = { query = it.take(100) },
                placeholder = "Search videos, posts or creators"
            )
            Text("Filter by content", color = ZyvoTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            FilterChipRow(
                options = listOf("All", "Videos", "Posts", "Music"),
                selected = selectedType,
                onSelected = { selectedType = it }
            )
            FilterChipRow(
                options = listOf("Latest", "Trending"),
                selected = selectedSort,
                onSelected = { selectedSort = it }
            )
        }
        if (query.isBlank()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Filled.Search, contentDescription = null, tint = ZyvoBlue, modifier = Modifier.size(32.dp))
                Spacer(Modifier.height(8.dp))
                Text("Search Zyvo", color = ZyvoTextPrimary, fontWeight = FontWeight.Bold)
                Text(
                    "Find creator names, captions and tagged categories.",
                    color = ZyvoMuted,
                    fontSize = 12.sp
                )
            }
        } else {
            Text(
                "Search results",
                color = ZyvoTextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
            ZyvoFeedScreen(
                api = api,
                token = token,
                contentType = when (selectedType) {
                    "Videos" -> "video"
                    "Posts" -> "post"
                    "Music" -> "audio"
                    else -> null
                },
                allowTextPosts = false,
                modifier = Modifier.weight(1f),
                searchQuery = query,
                sort = selectedSort.lowercase()
            )
        }
    }
}

@Composable
private fun ZyvoSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onClick: (() -> Unit)? = null,
    readOnly: Boolean = false,
    horizontalPadding: androidx.compose.ui.unit.Dp = 0.dp
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        readOnly = readOnly,
        placeholder = { Text(placeholder, fontSize = 12.sp) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search", tint = ZyvoMuted) },
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = ZyvoTextPrimary,
            unfocusedTextColor = ZyvoTextPrimary,
            focusedContainerColor = ZyvoPanel,
            unfocusedContainerColor = ZyvoPanel,
            focusedBorderColor = ZyvoPurple,
            unfocusedBorderColor = ZyvoBorder,
            cursorColor = ZyvoBlue
        )
    )
}

@Composable
private fun FilterChipRow(options: List<String>, selected: String, onSelected: (String) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options) { option ->
            FilterChip(
                title = option,
                selected = option == selected,
                onClick = { onSelected(option) }
            )
        }
    }
}

@Composable
private fun FilterChip(
    title: String,
    selected: Boolean,
    accent: Color = ZyvoPurple,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = if (selected) accent else ZyvoPanel,
        border = if (selected) null else BorderStroke(1.dp, ZyvoBorder)
    ) {
        Text(
            title,
            color = if (selected) Color.White else ZyvoTextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun ExploreShortcut(
    title: String,
    detail: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = ZyvoPanel,
        border = BorderStroke(1.dp, ZyvoBorder)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Box(
                modifier = Modifier.size(38.dp).clip(CircleShape).background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(21.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = ZyvoTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(detail, color = ZyvoMuted, fontSize = 9.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun CategoryBrowseCard(
    category: ZyvoCategory,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(17.dp),
        color = ZyvoPanel,
        border = BorderStroke(1.dp, ZyvoBorder)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(category.accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    category.title.first().toString(),
                    color = category.accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }
            Text(category.title, color = ZyvoTextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
            Text(
                category.subcategories.take(2).joinToString(" · ") { category.subcategoryTitle(it) },
                color = ZyvoMuted,
                fontSize = 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
