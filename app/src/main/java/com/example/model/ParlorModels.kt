package com.example.model

import androidx.annotation.DrawableRes
import com.example.R

sealed interface PuzzleArtwork {
    val id: String
    val title: String
    val subtitle: String
    val category: String
}

data class CuratedPuzzle(
    override val id: String,
    override val title: String,
    override val subtitle: String,
    override val category: String,
    @DrawableRes val drawableRes: Int,
    val recommendedMentor: MentorId
) : PuzzleArtwork

data class CustomPuzzle(
    override val id: String,
    override val title: String,
    val filePath: String,
    val addedAtMillis: Long
) : PuzzleArtwork {
    override val subtitle: String = "Personal Photo"
    override val category: String = "Custom Import"
}

enum class MentorId(
    val id: String,
    val displayName: String,
    val title: String,
    val specialty: String,
    val favoritePuzzleId: String,
    val bio: String,
    @DrawableRes val portraitRes: Int,
    val greetings: List<String>,
    val snapCheers: List<String>,
    val streakCheers: List<String>,
    val edgesCompleteCheers: List<String>,
    val halfwayCheers: List<String>,
    val rotationNudges: List<String>,
    val hintCornerLines: List<String>,
    val hintEdgeLines: List<String>,
    val hintInteriorLines: List<String>,
    val mentorPlacedLines: List<String>,
    val tidyLines: List<String>,
    val victoryCheers: List<String>
) {
    CAPTAIN(
        id = "captain",
        displayName = "Capt. Redbeard",
        title = "Harbor Navigator",
        specialty = "Border & Corner Charts",
        favoritePuzzleId = "harbor_beacon",
        bio = "A hearty retired sea captain who charts every jigsaw from the four corners inward by brass lantern light.",
        portraitRes = R.drawable.img_rival_captain_1797222828736,
        greetings = listOf(
            "Ahoy! Let's chart those four corners first and build a sturdy hull!",
            "Steady hands, friend—flip on Outer Edges if you want to frame the horizon!",
            "Nothing finer than a calm evening and a fresh timber-cut puzzle."
        ),
        snapCheers = listOf(
            "Bullseye! That piece locked tight as a ship's hatch!",
            "Fine eye, matey—smooth sailing!",
            "Click! Right into port she goes!"
        ),
        streakCheers = listOf(
            "Full wind in your sails! What a streak across the baize!",
            "Blimey, you're charting these waters faster than my first mate!",
            "Three bells and counting—unstoppable navigation!"
        ),
        edgesCompleteCheers = listOf(
            "Huzzah! The entire coastline frame is sealed! Now let's fill the harbor!",
            "Every outer edge locked in shipshape order—splendid work!"
        ),
        halfwayCheers = listOf(
            "Halfway across the strait! Land ho—the picture's coming alive!",
            "Past the halfway buoy! Keep that steady helm, friend!"
        ),
        rotationNudges = listOf(
            "Right harbor, wrong heading! Tap that piece to swing it 90° clockwise.",
            "Almost anchored! Give that piece a quick tap to rotate it upright."
        ),
        hintCornerLines = listOf(
            "Drop anchor on this glowing corner piece—it'll steady your whole frame!",
            "A lighthouse beacon for ye! That highlighted corner belongs in the golden outline."
        ),
        hintEdgeLines = listOf(
            "Chart this border piece along the golden edge silhouette!",
            "Here's a stout frame piece—line up its flat shore with the golden mark."
        ),
        hintInteriorLines = listOf(
            "Spyglass spotted a match! Steer the highlighted piece to the golden outline.",
            "Try guiding that brass-lit piece straight into the glowing bay!"
        ),
        mentorPlacedLines = listOf(
            "Allow an old captain to lend a steady hand—locked in place!",
            "Hoisted right into its berth for ye! Onward!"
        ),
        tidyLines = listOf(
            "All decks swabbed! Loose pieces tucked neatly back in the tray.",
            "Shipshape and Bristol fashion—table cleared for fresh maneuvers!"
        ),
        victoryCheers = listOf(
            "Magnificent voyage! Not a single piece adrift—tip of the captain's cap!",
            "Splendidly sailed from first corner to final click! Ready for another chart?"
        )
    ),
    DUCHESS(
        id = "duchess",
        displayName = "Lady Evelyn",
        title = "Parlour Curator",
        specialty = "Color & Brushwork",
        favoritePuzzleId = "botanical_conservatory",
        bio = "Curator of the Grand Drawing Room's art collection. She reads subtle brushstrokes, light, and color harmony effortlessly.",
        portraitRes = R.drawable.img_rival_duchess_1797222828540,
        greetings = listOf(
            "Delightful choice! Notice the brightest colors—they will guide your eye.",
            "The tea is poured and the pieces are freshly cut. Enjoy the calm.",
            "Take your time, darling—every brushstroke has its destined home."
        ),
        snapCheers = listOf(
            "Exquisite placement—just look how those colors bloom together!",
            "Oh, how seamless! A truly graceful fit.",
            "Lovely eye for detail—keep following that palette."
        ),
        streakCheers = listOf(
            "Bravo! Piece after piece falling into effortless harmony!",
            "My word, you have the eye of a gallery curator!",
            "Simply radiant momentum—this canvas is singing!"
        ),
        edgesCompleteCheers = listOf(
            "A gilt-edged frame, completed to perfection! Now for the heart of the painting.",
            "Marvelous! With the border framed, the interior details will blossom."
        ),
        halfwayCheers = listOf(
            "Halfway unveiled! Already it looks worthy of the drawing room mantel.",
            "Fifty percent complete—and every seam looks positively poised."
        ),
        rotationNudges = listOf(
            "You've found its exact home—simply tap the piece to turn it upright.",
            "So close, darling! One gentle tap to rotate it and it will click right in."
        ),
        hintCornerLines = listOf(
            "May I suggest this corner piece? It anchors the composition beautifully.",
            "A parlour courtesy—place the highlighted corner in the golden frame."
        ),
        hintEdgeLines = listOf(
            "Follow the border line—this highlighted edge piece belongs in the golden glow.",
            "Observe the edge colors on that glowing piece; its home awaits!"
        ),
        hintInteriorLines = listOf(
            "Notice how the hues on that highlighted piece echo the golden outline.",
            "A subtle clue: guide the brass-rimmed piece to the glowing silhouette."
        ),
        mentorPlacedLines = listOf(
            "Allow me to set that piece gently into place for you.",
            "There we are—tucked cleanly into the composition!"
        ),
        tidyLines = listOf(
            "All stray pieces gathered neatly back into the velvet tray.",
            "A tidy parlour table makes for the clearest mind."
        ),
        victoryCheers = listOf(
            "Magnificently assembled! A true masterpiece worthy of a standing ovation!",
            "Splendid work—every single piece placed with elegance and patience."
        )
    ),
    PROFESSOR(
        id = "professor",
        displayName = "Prof. Barnaby",
        title = "Master Scholar",
        specialty = "Tab Geometry & Logic",
        favoritePuzzleId = "fireside_study",
        bio = "Author of monographs on spatial geometry and classical pastimes. Calm, observant, and endlessly encouraging.",
        portraitRes = R.drawable.img_rival_professor_1797222827787,
        greetings = listOf(
            "Splendid! Study both the tab silhouettes and the hues—logic meets art.",
            "Adjusting my spectacles—let us assemble this picture methodically!",
            "Every interlocking curve is a tiny geometric deduction. Enjoy!"
        ),
        snapCheers = listOf(
            "Precisely deduced! Observe how the tabs lock with zero tolerance.",
            "Aha! Textbook spatial reasoning—well spotted!",
            "Capital fit! The surrounding geometry opens up nicely now."
        ),
        streakCheers = listOf(
            "Extraordinary cadence! You're solving these interlocks like a theorem!",
            "My word—a remarkable chain of deductions!",
            "Fascinating rhythm! Not a wasted movement on the entire board."
        ),
        edgesCompleteCheers = listOf(
            "Q.E.D. on the perimeter! The entire boundary is established!",
            "All outer borders solved—our coordinate frame is now complete."
        ),
        halfwayCheers = listOf(
            "Past the midpoint! Statistically, the second half accelerates delightfully.",
            "Halfway solved—fewer tray pieces means faster matches ahead!"
        ),
        rotationNudges = listOf(
            "Correct coordinates, rotated orientation! Tap the piece to turn it 90°.",
            "Aha—right locus, wrong angle! Tap once or twice to align it upright."
        ),
        hintCornerLines = listOf(
            "A scholar's starting axiom: secure that glowing corner piece first.",
            "Examine the highlighted corner—its two flat edges match the golden outline."
        ),
        hintEdgeLines = listOf(
            "Deduction suggests this border piece fits neatly inside the golden silhouette.",
            "Check the tab geometry of the highlighted edge piece—its slot glows on the board."
        ),
        hintInteriorLines = listOf(
            "Compare the tabs on that brass-highlighted piece with the glowing silhouette.",
            "An instructive clue: that highlighted piece interlocks right in the golden outline."
        ),
        mentorPlacedLines = listOf(
            "Permit me to demonstrate—locked cleanly into its coordinates!",
            "Piece aligned and seated! Now its neighbors will be much easier to spot."
        ),
        tidyLines = listOf(
            "Workspace cataloged! All loose pieces returned neatly to the tray.",
            "Order restored to the tabletop—ready for fresh analysis."
        ),
        victoryCheers = listOf(
            "Extraordinary! Every single interlock solved—a triumph of patience and wit!",
            "Bravo! I must record that splendid solve in my parlour ledger!"
        )
    );

    companion object {
        fun fromId(id: String): MentorId = entries.find { it.id == id } ?: DUCHESS
    }
}

object CuratedPuzzles {
    const val CATEGORY_TRAVEL = "Travel & Cities"
    const val CATEGORY_NATURE = "Nature & Seasons"
    const val CATEGORY_WILDLIFE = "Wildlife & Sea"
    const val CATEGORY_INTERIORS = "Cozy Interiors"
    const val CATEGORY_GARDENS = "Gardens & Countryside"
    const val CATEGORY_MARITIME_SKY = "Maritime & Sky"

    val categories: List<String> = listOf(
        CATEGORY_TRAVEL,
        CATEGORY_NATURE,
        CATEGORY_WILDLIFE,
        CATEGORY_INTERIORS,
        CATEGORY_GARDENS,
        CATEGORY_MARITIME_SKY
    )

    val all: List<CuratedPuzzle> = listOf(
        // Original 10 Parlor Classics (IDs preserved for save compatibility)
        CuratedPuzzle(
            id = "sunflower_cottage",
            title = "Sunflower Cottage",
            subtitle = "Blue shutters & summer blooms",
            category = CATEGORY_GARDENS,
            drawableRes = R.drawable.img_puzzle_sunflower_cottage_1797244522508,
            recommendedMentor = MentorId.DUCHESS
        ),
        CuratedPuzzle(
            id = "harbor_beacon",
            title = "Harbor Beacon",
            subtitle = "Golden sunset sailboats & lighthouse",
            category = CATEGORY_MARITIME_SKY,
            drawableRes = R.drawable.img_puzzle_harbor_lighthouse_1797244522028,
            recommendedMentor = MentorId.CAPTAIN
        ),
        CuratedPuzzle(
            id = "botanical_conservatory",
            title = "Glass Conservatory",
            subtitle = "Victorian ferns, orchids & stained glass",
            category = CATEGORY_GARDENS,
            drawableRes = R.drawable.img_puzzle_conservatory_1797244519366,
            recommendedMentor = MentorId.DUCHESS
        ),
        CuratedPuzzle(
            id = "fireside_study",
            title = "Fireside Study",
            subtitle = "Mahogany shelves, autumn glow & tabby cat",
            category = CATEGORY_INTERIORS,
            drawableRes = R.drawable.img_puzzle_autumn_library_1797244521229,
            recommendedMentor = MentorId.PROFESSOR
        ),
        CuratedPuzzle(
            id = "grand_parlor",
            title = "The Grand Parlour",
            subtitle = "Heirloom mahogany tabletop classic",
            category = CATEGORY_INTERIORS,
            drawableRes = R.drawable.img_parlor_hero_1797222826661,
            recommendedMentor = MentorId.PROFESSOR
        ),
        CuratedPuzzle(
            id = "alpine_express",
            title = "Alpine Steam Express",
            subtitle = "Crimson locomotive across a Swiss viaduct",
            category = CATEGORY_TRAVEL,
            drawableRes = R.drawable.img_puzzle_alpine_express_1797247997234,
            recommendedMentor = MentorId.PROFESSOR
        ),
        CuratedPuzzle(
            id = "venice_canal",
            title = "Venetian Twilight",
            subtitle = "Lantern-lit palazzos & drifting gondolas",
            category = CATEGORY_TRAVEL,
            drawableRes = R.drawable.img_puzzle_venice_canal_1797247998491,
            recommendedMentor = MentorId.DUCHESS
        ),
        CuratedPuzzle(
            id = "japanese_garden",
            title = "Kyoto Blossom Bridge",
            subtitle = "Cherry blossoms, koi pond & pagoda",
            category = CATEGORY_GARDENS,
            drawableRes = R.drawable.img_puzzle_japanese_garden_1797247998991,
            recommendedMentor = MentorId.DUCHESS
        ),
        CuratedPuzzle(
            id = "sailing_galleon",
            title = "Clipper at Dawn",
            subtitle = "Tall ship cutting through sunrise waves",
            category = CATEGORY_MARITIME_SKY,
            drawableRes = R.drawable.img_puzzle_sailing_galleon_1797248000570,
            recommendedMentor = MentorId.CAPTAIN
        ),
        CuratedPuzzle(
            id = "paris_bookshop",
            title = "Montmartre Bookshop",
            subtitle = "Autumn café, antique books & cobblestones",
            category = CATEGORY_TRAVEL,
            drawableRes = R.drawable.img_puzzle_paris_bookshop_1797248000623,
            recommendedMentor = MentorId.PROFESSOR
        ),
        // Travel, Architecture & European Classics
        CuratedPuzzle(
            id = "amalfi_cliffside",
            title = "Amalfi Lemon Coast",
            subtitle = "Pastel cliffside villas & turquoise sea",
            category = CATEGORY_TRAVEL,
            drawableRes = R.drawable.img_amalfi_cliffside_1797296579953,
            recommendedMentor = MentorId.CAPTAIN
        ),
        CuratedPuzzle(
            id = "prague_bridge",
            title = "Prague Lantern Bridge",
            subtitle = "Dusk spires & warm riverfront lamps",
            category = CATEGORY_TRAVEL,
            drawableRes = R.drawable.img_prague_bridge_1797296583129,
            recommendedMentor = MentorId.PROFESSOR
        ),
        CuratedPuzzle(
            id = "santorini_sunset",
            title = "Santorini Sunset",
            subtitle = "Cobalt domes & golden Aegean horizon",
            category = CATEGORY_TRAVEL,
            drawableRes = R.drawable.img_santorini_sunset_1797296606094,
            recommendedMentor = MentorId.CAPTAIN
        ),
        CuratedPuzzle(
            id = "tuscany_vineyard",
            title = "Tuscan Villa Hills",
            subtitle = "Cypress lane, vineyards & warm dusk",
            category = CATEGORY_GARDENS,
            drawableRes = R.drawable.img_tuscany_vineyard_1797296606519,
            recommendedMentor = MentorId.DUCHESS
        ),
        CuratedPuzzle(
            id = "scottish_castle",
            title = "Highland Loch Castle",
            subtitle = "Stone fortress, heather & misty peaks",
            category = CATEGORY_NATURE,
            drawableRes = R.drawable.img_scottish_castle_1797296607537,
            recommendedMentor = MentorId.CAPTAIN
        ),
        CuratedPuzzle(
            id = "moroccan_courtyard",
            title = "Marrakech Courtyard",
            subtitle = "Zellige tilework, brass lamps & orange trees",
            category = CATEGORY_TRAVEL,
            drawableRes = R.drawable.img_moroccan_courtyard_1797296607797,
            recommendedMentor = MentorId.DUCHESS
        ),
        CuratedPuzzle(
            id = "swiss_chalet",
            title = "Lauterbrunnen Valley",
            subtitle = "Timber chalets, wildflowers & alpine falls",
            category = CATEGORY_NATURE,
            drawableRes = R.drawable.img_swiss_chalet_1797296609050,
            recommendedMentor = MentorId.PROFESSOR
        ),
        CuratedPuzzle(
            id = "holland_windmills",
            title = "Tulip Windmill Canal",
            subtitle = "Ribbon tulip fields & historic Dutch mills",
            category = CATEGORY_GARDENS,
            drawableRes = R.drawable.img_holland_windmills_1797296609759,
            recommendedMentor = MentorId.DUCHESS
        ),
        // Nature & Seasons
        CuratedPuzzle(
            id = "aurora_cabin",
            title = "Northern Lights Cabin",
            subtitle = "Emerald aurora over a snowy timber lodge",
            category = CATEGORY_NATURE,
            drawableRes = R.drawable.img_aurora_cabin_1797296667472,
            recommendedMentor = MentorId.CAPTAIN
        ),
        CuratedPuzzle(
            id = "redwood_waterfall",
            title = "Redwood Falls",
            subtitle = "Sunbeams, mossy cascade & forest ferns",
            category = CATEGORY_NATURE,
            drawableRes = R.drawable.img_redwood_waterfall_1797296668518,
            recommendedMentor = MentorId.DUCHESS
        ),
        CuratedPuzzle(
            id = "lavender_provence",
            title = "Provence Lavender",
            subtitle = "Sunrise farmhouse & sweeping violet rows",
            category = CATEGORY_GARDENS,
            drawableRes = R.drawable.img_lavender_provence_1797296668170,
            recommendedMentor = MentorId.DUCHESS
        ),
        CuratedPuzzle(
            id = "autumn_covered",
            title = "Autumn Covered Bridge",
            subtitle = "Crimson maples over a New England brook",
            category = CATEGORY_NATURE,
            drawableRes = R.drawable.img_autumn_covered_1797296668530,
            recommendedMentor = MentorId.PROFESSOR
        ),
        CuratedPuzzle(
            id = "desert_canyon",
            title = "Red Rock Canyon",
            subtitle = "Terracotta spires, turquoise river & cacti",
            category = CATEGORY_NATURE,
            drawableRes = R.drawable.img_desert_canyon_1797296669703,
            recommendedMentor = MentorId.CAPTAIN
        ),
        CuratedPuzzle(
            id = "misty_fjord",
            title = "Norwegian Fjord",
            subtitle = "Silver waterfalls, sapphire water & boathouse",
            category = CATEGORY_NATURE,
            drawableRes = R.drawable.img_misty_fjord_1797296670536,
            recommendedMentor = MentorId.CAPTAIN
        ),
        CuratedPuzzle(
            id = "cherry_temple",
            title = "Blossom Hill Pagoda",
            subtitle = "Vermilion temple framed in spring sakura",
            category = CATEGORY_NATURE,
            drawableRes = R.drawable.img_cherry_temple_1797296669076,
            recommendedMentor = MentorId.DUCHESS
        ),
        CuratedPuzzle(
            id = "sunlit_orchard",
            title = "Heritage Apple Orchard",
            subtitle = "Harvest baskets beside a mossy stone wall",
            category = CATEGORY_GARDENS,
            drawableRes = R.drawable.img_sunlit_orchard_1797296673032,
            recommendedMentor = MentorId.DUCHESS
        ),
        // Wildlife & Marine
        CuratedPuzzle(
            id = "coral_reef",
            title = "Sunlit Coral Reef",
            subtitle = "Sea turtles, clownfish & turquoise beams",
            category = CATEGORY_WILDLIFE,
            drawableRes = R.drawable.img_coral_reef_1797296696089,
            recommendedMentor = MentorId.CAPTAIN
        ),
        CuratedPuzzle(
            id = "peacock_garden",
            title = "Estate Peacock",
            subtitle = "Jeweled plumes, climbing roses & wisteria",
            category = CATEGORY_WILDLIFE,
            drawableRes = R.drawable.img_peacock_garden_1797296697770,
            recommendedMentor = MentorId.DUCHESS
        ),
        CuratedPuzzle(
            id = "fox_meadow",
            title = "Woodland Red Fox",
            subtitle = "Silver birches, poppies & darting bluebirds",
            category = CATEGORY_WILDLIFE,
            drawableRes = R.drawable.img_fox_meadow_1797296696575,
            recommendedMentor = MentorId.DUCHESS
        ),
        CuratedPuzzle(
            id = "owl_library",
            title = "Scholar's Barn Owl",
            subtitle = "Brass armillary globe & starlit study window",
            category = CATEGORY_WILDLIFE,
            drawableRes = R.drawable.img_owl_library_1797296699032,
            recommendedMentor = MentorId.PROFESSOR
        ),
        CuratedPuzzle(
            id = "butterfly_meadow",
            title = "Butterfly Meadow",
            subtitle = "Morphos, monarchs & late-summer blooms",
            category = CATEGORY_WILDLIFE,
            drawableRes = R.drawable.img_butterfly_meadow_1797296698203,
            recommendedMentor = MentorId.DUCHESS
        ),
        CuratedPuzzle(
            id = "koi_lotus",
            title = "Koi & Lotus Pond",
            subtitle = "Scarlet koi gliding under pink lotus petals",
            category = CATEGORY_WILDLIFE,
            drawableRes = R.drawable.img_koi_lotus_1797296699682,
            recommendedMentor = MentorId.DUCHESS
        ),
        CuratedPuzzle(
            id = "puffin_cliffs",
            title = "Puffin Sea Cliffs",
            subtitle = "Atlantic puffins, sea thrift & basalt stacks",
            category = CATEGORY_WILDLIFE,
            drawableRes = R.drawable.img_puffin_cliffs_1797296701038,
            recommendedMentor = MentorId.CAPTAIN
        ),
        CuratedPuzzle(
            id = "safari_acacia",
            title = "Savanna Sunset",
            subtitle = "Elephants, giraffes & glowing crimson sky",
            category = CATEGORY_WILDLIFE,
            drawableRes = R.drawable.img_safari_acacia_1797296700050,
            recommendedMentor = MentorId.CAPTAIN
        ),
        // Cozy Interiors, Crafts & Still Life
        CuratedPuzzle(
            id = "bakery_window",
            title = "Twilight Patisserie",
            subtitle = "Warm croissants, macarons & cobblestone lane",
            category = CATEGORY_INTERIORS,
            drawableRes = R.drawable.img_bakery_window_1797296722862,
            recommendedMentor = MentorId.DUCHESS
        ),
        CuratedPuzzle(
            id = "teatime_parlor",
            title = "Afternoon Tea Parlour",
            subtitle = "Cobalt porcelain, hydrangeas & berry scones",
            category = CATEGORY_INTERIORS,
            drawableRes = R.drawable.img_teatime_parlor_1797296722513,
            recommendedMentor = MentorId.DUCHESS
        ),
        CuratedPuzzle(
            id = "antique_clockshop",
            title = "Clockmaker's Shop",
            subtitle = "Carved pendulums, brass gears & stained lamps",
            category = CATEGORY_INTERIORS,
            drawableRes = R.drawable.img_antique_clockshop_1797296724548,
            recommendedMentor = MentorId.PROFESSOR
        ),
        CuratedPuzzle(
            id = "greenhouse_orchids",
            title = "Orchid Potting Bench",
            subtitle = "Jewel orchids, terracotta pots & brass cans",
            category = CATEGORY_INTERIORS,
            drawableRes = R.drawable.img_greenhouse_orchids_1797296724991,
            recommendedMentor = MentorId.DUCHESS
        ),
        CuratedPuzzle(
            id = "violin_atelier",
            title = "Cremona Violin Atelier",
            subtitle = "Honey-varnished strings & sunlit luthier bench",
            category = CATEGORY_INTERIORS,
            drawableRes = R.drawable.img_violin_atelier_1797296725773,
            recommendedMentor = MentorId.PROFESSOR
        ),
        CuratedPuzzle(
            id = "vintage_train",
            title = "Alpine Dining Car",
            subtitle = "Crimson velvet booths & twilight peaks outside",
            category = CATEGORY_INTERIORS,
            drawableRes = R.drawable.img_vintage_train_1797296726431,
            recommendedMentor = MentorId.PROFESSOR
        ),
        CuratedPuzzle(
            id = "quilt_parlor",
            title = "Sunlit Quilting Room",
            subtitle = "Star-pattern quilts, rainbow bolts & tabby cat",
            category = CATEGORY_INTERIORS,
            drawableRes = R.drawable.img_quilt_parlor_1797296724184,
            recommendedMentor = MentorId.DUCHESS
        ),
        CuratedPuzzle(
            id = "spice_market",
            title = "Mediterranean Spice Stall",
            subtitle = "Saffron mounds, turquoise bowls & brass lamps",
            category = CATEGORY_TRAVEL,
            drawableRes = R.drawable.img_spice_market_1797296726612,
            recommendedMentor = MentorId.CAPTAIN
        ),
        // Sky, Maritime, Festivals & Wonder
        CuratedPuzzle(
            id = "balloon_valley",
            title = "Cappadocia Dawn",
            subtitle = "Patterned hot air balloons over golden spires",
            category = CATEGORY_MARITIME_SKY,
            drawableRes = R.drawable.img_balloon_valley_1797296748697,
            recommendedMentor = MentorId.CAPTAIN
        ),
        CuratedPuzzle(
            id = "lantern_harbor",
            title = "Sky Lantern Harbor",
            subtitle = "Glowing paper lanterns & twilight river bridge",
            category = CATEGORY_MARITIME_SKY,
            drawableRes = R.drawable.img_lantern_harbor_1797296747352,
            recommendedMentor = MentorId.DUCHESS
        ),
        CuratedPuzzle(
            id = "carousel_twilight",
            title = "Twilight Carousel",
            subtitle = "Gilded steeds & golden reflections on stone",
            category = CATEGORY_MARITIME_SKY,
            drawableRes = R.drawable.img_carousel_twilight_1797296749401,
            recommendedMentor = MentorId.DUCHESS
        ),
        CuratedPuzzle(
            id = "observatory_dome",
            title = "Starlight Observatory",
            subtitle = "Brass refractor telescope & Milky Way sky",
            category = CATEGORY_MARITIME_SKY,
            drawableRes = R.drawable.img_observatory_dome_1797296749132,
            recommendedMentor = MentorId.PROFESSOR
        ),
        CuratedPuzzle(
            id = "fishing_harbor",
            title = "Lobster Wharf Harbor",
            subtitle = "Colorful boats, buoys & New England gulls",
            category = CATEGORY_MARITIME_SKY,
            drawableRes = R.drawable.img_fishing_harbor_1797296751341,
            recommendedMentor = MentorId.CAPTAIN
        ),
        CuratedPuzzle(
            id = "winter_village",
            title = "Alpine Winter Square",
            subtitle = "Horse-drawn sleigh, sparkling tree & snow",
            category = CATEGORY_NATURE,
            drawableRes = R.drawable.img_winter_village_1797296751771,
            recommendedMentor = MentorId.PROFESSOR
        ),
        CuratedPuzzle(
            id = "stained_cathedral",
            title = "Rose Window Cathedral",
            subtitle = "Jewel-toned sunbeams across Gothic arches",
            category = CATEGORY_TRAVEL,
            drawableRes = R.drawable.img_stained_cathedral_1797296752488,
            recommendedMentor = MentorId.PROFESSOR
        ),
        CuratedPuzzle(
            id = "flower_barge",
            title = "Amsterdam Flower Barge",
            subtitle = "Canal bridge, tulips & historic brick gables",
            category = CATEGORY_TRAVEL,
            drawableRes = R.drawable.img_flower_barge_1797296752094,
            recommendedMentor = MentorId.DUCHESS
        )
    )

    fun byId(id: String): CuratedPuzzle? = all.find { it.id == id }
}

data class GuideSection(
    val title: String,
    val summary: String,
    val tip: String
)

object ParlorPuzzlerGuide {
    val sections: List<GuideSection> = listOf(
        GuideSection(
            title = "Dragging & Placing Pieces",
            summary = "Scroll horizontally across the velvet piece tray at the bottom, then press and hold any piece briefly until it lifts to drag it onto the baize board. You can also tap a piece in the tray to select it and tap anywhere on the board to place it.",
            tip = "Drop pieces near their matching slot and they'll snap cleanly into place with a warm wooden click."
        ),
        GuideSection(
            title = "Rotating Pieces",
            summary = "When Rotation Mode is enabled, pieces arrive turned in 90° increments. Tap any loose piece on the board—or tap the Rotate 90° button on a selected tray piece—to spin it clockwise.",
            tip = "If you drop a rotated piece right over its true spot, it pauses there with a brass ring—tap it upright and it snaps right in!"
        ),
        GuideSection(
            title = "Outer Edges Filter",
            summary = "Tap the dashed-frame Edges button in the top bar to filter your tray down to flat-sided border pieces only. Once every outer edge is placed, the tray automatically reveals the remaining interior pieces.",
            tip = "Capt. Redbeard swears by anchoring all four corners before tackling the sky or foliage."
        ),
        GuideSection(
            title = "Mentor Hints & Encouragement",
            summary = "Choose Capt. Redbeard, Lady Evelyn, or Prof. Barnaby as your table companion. Tap the lightbulb Hint button once to highlight a smart piece and glow its exact silhouette on the board. Tap Hint a second time if you'd like your mentor to gently seat the piece for you.",
            tip = "Tap your mentor's portrait at any time for a fresh word of encouragement."
        ),
        GuideSection(
            title = "Table Tools & Custom Photos",
            summary = "Use the Sweep brush to tidy loose board pieces back into the tray, the Hatch icon for a faint ghost reference on the mat, and the Eye button to peek at the full artwork. You can also import any photo from your device in the Gallery!",
            tip = "For larger puzzles (36 to 500 pieces), tap the Zoom toggle or pinch the board with two fingers to inspect fine details up close."
        )
    )
}
