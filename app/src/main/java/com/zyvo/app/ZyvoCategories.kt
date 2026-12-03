package com.zyvo.app

import androidx.compose.ui.graphics.Color

internal data class ZyvoCategory(
    val slug: String,
    val title: String,
    val subcategories: List<String>,
    val relatedSlugs: List<String>,
    val accent: Color
)

internal val zyvoCategories = listOf(
    ZyvoCategory("entertainment", "Entertainment", listOf("movies", "comedy", "culture", "celebrity"), listOf("music", "gaming", "travel"), Color(0xFFDC4C75)),
    ZyvoCategory("technology", "Technology", listOf("software", "gadgets", "coding", "startups"), listOf("ai-and-innovation", "education", "gaming"), Color(0xFF3977D5)),
    ZyvoCategory("education", "Education", listOf("tutorials", "study-tips", "courses", "languages"), listOf("technology", "science", "career-development"), Color(0xFF7956D8)),
    ZyvoCategory("science", "Science", listOf("astronomy", "biology", "physics", "environment"), listOf("education", "technology", "ai-and-innovation"), Color(0xFF2C9B89)),
    ZyvoCategory("sports", "Sports", listOf("football", "cricket", "fitness", "motorsport"), listOf("entertainment", "travel", "photography"), Color(0xFF388A54)),
    ZyvoCategory("music", "Music", listOf("originals", "covers", "instruments", "production"), listOf("entertainment", "video-editing", "gaming"), Color(0xFF9A55C8)),
    ZyvoCategory("gaming", "Gaming", listOf("gameplay", "esports", "reviews", "guides"), listOf("technology", "entertainment", "animation"), Color(0xFF6456CA)),
    ZyvoCategory("travel", "Travel", listOf("destinations", "itineraries", "outdoors", "travel-food"), listOf("photography", "food", "sports"), Color(0xFF258FA1)),
    ZyvoCategory("food", "Food", listOf("recipes", "baking", "restaurants", "nutrition"), listOf("travel", "diy-and-handmade", "fashion"), Color(0xFFD87C32)),
    ZyvoCategory("business", "Business", listOf("startups", "finance", "marketing", "leadership"), listOf("career-development", "technology", "education"), Color(0xFF3F6F9F)),
    ZyvoCategory("art-and-design", "Art and Design", listOf("illustration", "graphic-design", "product-design", "typography"), listOf("photography", "animation", "fashion"), Color(0xFFBD5D8F)),
    ZyvoCategory("photography", "Photography", listOf("portraits", "landscape", "street", "editing"), listOf("travel", "art-and-design", "video-editing"), Color(0xFF5476A9)),
    ZyvoCategory("animation", "Animation", listOf("2d", "3d", "motion-graphics", "characters"), listOf("gaming", "art-and-design", "3d-and-cad"), Color(0xFF7852B8)),
    ZyvoCategory("3d-and-cad", "3D and CAD", listOf("modeling", "architecture", "product-design", "tutorials"), listOf("animation", "interior-design", "technology"), Color(0xFF3E8D9A)),
    ZyvoCategory("video-editing", "Video Editing", listOf("tutorials", "transitions", "color-grading", "workflow"), listOf("photography", "music", "animation"), Color(0xFF3D69C6)),
    ZyvoCategory("diy-and-handmade", "DIY and Handmade", listOf("crafts", "woodworking", "sewing", "repairs"), listOf("fashion", "interior-design", "art-and-design"), Color(0xFFB36A3D)),
    ZyvoCategory("fashion", "Fashion", listOf("outfits", "styling", "beauty", "streetwear"), listOf("photography", "art-and-design", "diy-and-handmade"), Color(0xFFD44D91)),
    ZyvoCategory("interior-design", "Interior Design", listOf("rooms", "furniture", "decor", "planning"), listOf("3d-and-cad", "diy-and-handmade", "art-and-design"), Color(0xFF63806A)),
    ZyvoCategory("ai-and-innovation", "AI and Innovation", listOf("ai-tools", "research", "prompts", "robotics"), listOf("technology", "science", "education"), Color(0xFF535BCC)),
    ZyvoCategory("career-development", "Career Development", listOf("resumes", "interviews", "skills", "portfolios"), listOf("business", "education", "technology"), Color(0xFF4D7B86))
)

internal fun ZyvoCategory.subcategoryTitle(subcategory: String): String =
    subcategory.replace('-', ' ').replaceFirstChar { it.uppercase() }

internal fun findZyvoCategory(slug: String?): ZyvoCategory? =
    zyvoCategories.firstOrNull { it.slug == slug }
