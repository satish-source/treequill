package dev.treequill.app.core

data class GrowthExampleStage(
    val stepLabel: String,
    val timeframe: String,
    val stageTitle: String,
    val heightExample: String,
    val statusBadge: String,
    val caption: String
)

data class NatureMoralThought(
    val id: String,
    val theme: String,
    val quote: String,
    val reflection: String
)

data class FieldPlantingGuide(
    val slug: String,
    val title: String,
    val audience: String,
    val summary: String,
    val checklist: List<String>
)

/**
 * Curated Treequill field guides, 5-year example timeline, and nature stewardship reflections
 * matching the website content cleanly inside offline-ready native screens.
 */
object WebsiteContentCatalog {

    val growthJourneyExamples: List<GrowthExampleStage> = listOf(
        GrowthExampleStage(
            stepLabel = "01",
            timeframe = "Day 1",
            stageTitle = "Sapling planted",
            heightExample = "~35 cm tall",
            statusBadge = "Staked & watered",
            caption = "Pin coordinates, fit a protective stake or bamboo guard, soak the root basin, and set your first check-in reminder."
        ),
        GrowthExampleStage(
            stepLabel = "02",
            timeframe = "Year 1",
            stageTitle = "Established sapling",
            heightExample = "~1.2 m tall",
            statusBadge = "Thriving (roots set)",
            caption = "After surviving its first dry summer with regular watering check-ins, new leaves flush along a firm stem."
        ),
        GrowthExampleStage(
            stepLabel = "03",
            timeframe = "Year 3",
            stageTitle = "Young tree",
            heightExample = "~3.1 m tall",
            statusBadge = "Independent trunk",
            caption = "Support stakes are removed cleanly as the woody trunk thickens, casting early shade over the grass."
        ),
        GrowthExampleStage(
            stepLabel = "04",
            timeframe = "Year 5",
            stageTitle = "Mature canopy",
            heightExample = "~5.8 m tall",
            statusBadge = "Full shade canopy",
            caption = "Five seasons of logged survival and care turn one tiny sapling into lasting cooling shade, bird shelter, and neighborhood pride."
        )
    )

    val natureMoralThoughts: List<NatureMoralThought> = listOf(
        NatureMoralThought(
            id = "moral-shade",
            theme = "Patience & Legacy",
            quote = "Someone rests in cool shade today because another hand protected a fragile sapling years ago.",
            reflection = "Planting a tree rarely rewards you the same week. Care today becomes comfort for the next generation."
        ),
        NatureMoralThought(
            id = "moral-care",
            theme = "Responsibility Beyond Day One",
            quote = "Planting a sapling takes ten minutes; guarding it through its first dry season turns hope into shade.",
            reflection = "Count survival, not just holes dug. A single followed-up tree beats ten forgotten saplings."
        ),
        NatureMoralThought(
            id = "moral-roots",
            theme = "Quiet Strength",
            quote = "Nature never rushes — deep underground roots grow twice as strong before a crown rises toward the sky.",
            reflection = "Steady watering and patience during year one create resilience that lasts for decades."
        ),
        NatureMoralThought(
            id = "moral-generosity",
            theme = "Selfless Giving",
            quote = "A tree does not ask who planted it or who passes beneath it; it offers clean air and shade to all alike.",
            reflection = "Every healthy tree becomes a living gift to neighbors, birds, soil, and the climate."
        ),
        NatureMoralThought(
            id = "moral-replant",
            theme = "Resilience After Loss",
            quote = "Even if a young sapling is lost to carelessness or storm, replanting the exact same spot proves care outlasts damage.",
            reflection = "When a site fails once, stronger protection guards and a second try can still raise a lasting canopy."
        ),
        NatureMoralThought(
            id = "moral-steward",
            theme = "Shared Earth",
            quote = "We do not inherit healthy soil and green streets from our elders alone — we borrow them from our children.",
            reflection = "Recording and caring for local trees leaves honest proof of stewardship behind."
        ),
        NatureMoralThought(
            id = "moral-water",
            theme = "Quiet Promise",
            quote = "Every bucket of water carried to a thirsty sapling in summer is a quiet promise kept to the earth.",
            reflection = "Consistent small acts of care during hot months decide whether a young tree reaches its second rainy season."
        ),
        NatureMoralThought(
            id = "moral-guard",
            theme = "Shielding the Vulnerable",
            quote = "True kindness protects what cannot defend itself — a simple guard gives a young stem time to stand tall.",
            reflection = "Saplings face grazing livestock, mowers, and fierce winds long before their bark grows thick enough to endure."
        ),
        NatureMoralThought(
            id = "moral-habitat",
            theme = "Living Neighborhood",
            quote = "When you raise one native tree, you do not plant wood alone — you build a home for birds, bees, shade, and rain.",
            reflection = "Each surviving canopy stitches back broken corridors of pollination, shelter, and living topsoil."
        ),
        NatureMoralThought(
            id = "moral-native",
            theme = "Respect for Place",
            quote = "The wisest canopy belongs to the soil it grows in; native trees know local rains and droughts better than any blueprint.",
            reflection = "Choosing regionally adapted species reduces summer water stress and nourishes local ecosystems naturally."
        ),
        NatureMoralThought(
            id = "moral-community",
            theme = "Shared Hands",
            quote = "One planter begins a tree line, but a neighborhood that checks on its saplings turns bare roads into living avenues.",
            reflection = "Schools, families, and community groups keeping simple care notes keep young groves alive year after year."
        ),
        NatureMoralThought(
            id = "moral-gratitude",
            theme = "Living Gratitude",
            quote = "Gratitude toward nature is not spoken only in words — it is written in living leaves, guarded trunks, and cooler soil.",
            reflection = "Leaving a street corner greener and cooler than we found it is a lasting gift anyone can help grow."
        )
    )

    val fieldPlantingGuides: List<FieldPlantingGuide> = listOf(
        FieldPlantingGuide(
            slug = "monsoon-tropical-planting",
            title = "Monsoon & Tropical Tree Planting Guide",
            audience = "South Asia, Southeast Asia, East Africa & tropical coasts",
            summary = "Timing, pit preparation, drainage, and dry-season survival tips for monsoon and tropical plantings.",
            checklist = listOf(
                "Dig 60×60×60 cm pits two weeks ahead so sun aerates soil.",
                "Mix compost gently without pooling water near the root collar.",
                "Stake against monsoon gusts and add thorny/wire guard against goats.",
                "Schedule 14-day summer watering reminders once monsoon ends."
            )
        ),
        FieldPlantingGuide(
            slug = "school-tree-planting-guide",
            title = "School Tree Planting Project Guide",
            audience = "Teachers, colleges & student eco-clubs",
            summary = "Plan a campus planting drive, assign student care squads, print QR stake tags, and log growth.",
            checklist = listOf(
                "Assign 3 students per tree spot to own weekly watering.",
                "Pick hardy fruiting/shade trees (Guava, Neem, Peepal, Apple).",
                "Print QR Stake Tags so students scan & log height check-ins.",
                "Use Team Challenges to track whole-school survival rates."
            )
        ),
        FieldPlantingGuide(
            slug = "urban-shade-tree-planting",
            title = "Urban Shade Tree Planting Guide",
            audience = "Homeowners, apartments & street volunteers",
            summary = "Choose deep-rooted shade species for courtyards and streets while protecting pavements and pipes.",
            checklist = listOf(
                "Keep at least 2.5 m clearance from underground water pipes and walls.",
                "Protect street saplings with sturdy tree cages against mowers.",
                "Mulch 5 cm around root basin (clear of bark) to retain moisture."
            )
        ),
        FieldPlantingGuide(
            slug = "ngo-reforestation-tracking",
            title = "NGO Reforestation & Survival Tracking Guide",
            audience = "Non-profits, watershed groups & nurseries",
            summary = "Map multi-plot restoration sites offline, verify proof photos, and export CSV/GeoJSON donor audit trails.",
            checklist = listOf(
                "Use offline field capture with site proof photos at every pit.",
                "Track losses honestly with cause tags (grazing, drought, mower) and replant spots.",
                "Export GeoJSON for QGIS/Google Earth and issue QR certificates."
            )
        ),
        FieldPlantingGuide(
            slug = "company-csr-tree-drives",
            title = "Company CSR & Employee Tree Drive Guide",
            audience = "Sustainability leads, HR & volunteer coordinators",
            summary = "Run transparent employee drives with verifiable proof photos and branded A4 PDF impact reports.",
            checklist = listOf(
                "Create a Team Organization workspace and invite employee leads.",
                "Require site proof photos on planting day so counts stay audited.",
                "Schedule quarterly survival follow-ups instead of single-day PR counts."
            )
        ),
        FieldPlantingGuide(
            slug = "temperate-autumn-planting",
            title = "Temperate Autumn & Dormant Planting Guide",
            audience = "Temperate North America, Europe, East Asia & mountain regions",
            summary = "Plant deciduous and conifer saplings during dormant autumn/early spring months for strong roots.",
            checklist = listOf(
                "Plant after leaf-drop while soil stays above freezing.",
                "Locate root flare level with surrounding soil—never bury the trunk.",
                "Wrap young bark guards in winter against deer rub and rodents."
            )
        )
    )
}
