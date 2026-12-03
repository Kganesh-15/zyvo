const categories = [
  { slug: "entertainment", subcategories: ["movies", "comedy", "culture", "celebrity"] },
  { slug: "technology", subcategories: ["software", "gadgets", "coding", "startups"] },
  { slug: "education", subcategories: ["tutorials", "study-tips", "courses", "languages"] },
  { slug: "science", subcategories: ["astronomy", "biology", "physics", "environment"] },
  { slug: "sports", subcategories: ["football", "cricket", "fitness", "motorsport"] },
  { slug: "music", subcategories: ["originals", "covers", "instruments", "production"] },
  { slug: "gaming", subcategories: ["gameplay", "esports", "reviews", "guides"] },
  { slug: "travel", subcategories: ["destinations", "itineraries", "outdoors", "travel-food"] },
  { slug: "food", subcategories: ["recipes", "baking", "restaurants", "nutrition"] },
  { slug: "business", subcategories: ["startups", "finance", "marketing", "leadership"] },
  { slug: "art-and-design", subcategories: ["illustration", "graphic-design", "product-design", "typography"] },
  { slug: "photography", subcategories: ["portraits", "landscape", "street", "editing"] },
  { slug: "animation", subcategories: ["2d", "3d", "motion-graphics", "characters"] },
  { slug: "3d-and-cad", subcategories: ["modeling", "architecture", "product-design", "tutorials"] },
  { slug: "video-editing", subcategories: ["tutorials", "transitions", "color-grading", "workflow"] },
  { slug: "diy-and-handmade", subcategories: ["crafts", "woodworking", "sewing", "repairs"] },
  { slug: "fashion", subcategories: ["outfits", "styling", "beauty", "streetwear"] },
  { slug: "interior-design", subcategories: ["rooms", "furniture", "decor", "planning"] },
  { slug: "ai-and-innovation", subcategories: ["ai-tools", "research", "prompts", "robotics"] },
  { slug: "career-development", subcategories: ["resumes", "interviews", "skills", "portfolios"] },
];

const categoriesBySlug = new Map(categories.map((category) => [category.slug, category]));

module.exports = { categories, categoriesBySlug };
