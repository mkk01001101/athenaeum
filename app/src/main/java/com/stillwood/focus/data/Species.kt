package com.stillwood.focus.data

import androidx.compose.ui.graphics.Color
import java.util.Calendar

enum class Category(val label: String) { TREE("Trees"), SHRUB("Shrubs"), FLOWER("Flowers") }

/**
 * Menu group and buying rules for a plant. [months] (Calendar.MONTH, 0 = Jan, in season order) limits when it can be
 * bought; [milestone]/[legendary] plants are prizes for total focus hours instead. [accent] tints glows and dots.
 */
data class Palette(
    val name: String,
    val accent: Long = 0xFF7A5EC6,
    val months: Set<Int> = emptySet(),
    val milestone: Boolean = false,
    val legendary: Boolean = false,
    val rare: Boolean = false,
)

/** Hours of healthy focus → big prize. Legendary plants are granted automatically when you get there. */
data class Milestone(val hours: Int, val coins: Int, val speciesId: Int?, val title: String)

val MILESTONES = listOf(
    Milestone(10, 500, null, "Dedicated Sprout"),
    Milestone(25, 1_000, null, "Grove Tender"),
    Milestone(50, 2_000, 204, "Comet Sprout"),
    Milestone(100, 5_000, 892, "Singularity Bloom"),
    Milestone(200, 10_000, 406, "Phoenix Fern"),
)

/**
 * Six growth stages (sprout, sapling, developing, flowering, fruiting, ancient), reached at [STAGE_MINUTES]: quick
 * at first, slower as the plant matures, with a full 3-hour session reaching the ancient stage.
 */
const val MAX_MINUTES = 180
const val MAX_STAGE = 6
/**
 * The minute of focus at which each stage is reached: like a real plant, it races through sprout and sapling, then
 * slows down as it matures (gaps of 10, 15, 25, 50 and 80 minutes).
 */
val STAGE_MINUTES = intArrayOf(0, 10, 25, 50, 100, 180)

/** The stage a plant reaches after [minutes] of focus. */
fun stagesFor(minutes: Int): Int = (1 + (1 until MAX_STAGE).count { minutes >= STAGE_MINUTES[it] }).coerceIn(1, MAX_STAGE)

/**
 * The stage showing [elapsedMin] into a session. A stopwatch follows [STAGE_MINUTES] directly; a timer squeezes the
 * same curve into its length, so it still grows fast at first and reaches its final stage right at the end.
 */
fun liveStageFor(elapsedMin: Float, plannedMin: Int?): Int {
    // a stopwatch past 3 hours starts growing the next plant from scratch
    if (plannedMin == null) return stagesFor(elapsedMin.toInt() % MAX_MINUTES)
    val n = stagesFor(plannedMin)
    if (n <= 1) return 1
    val scale = plannedMin / STAGE_MINUTES[n - 1].toFloat()
    return (1 + (1 until n).count { elapsedMin >= STAGE_MINUTES[it] * scale }).coerceIn(1, n)
}
fun stageGrowth(stage: Int): Float = stage / MAX_STAGE.toFloat()
fun growthToStage(growth: Float): Int = kotlin.math.ceil(growth * MAX_STAGE).toInt().coerceIn(1, MAX_STAGE)
/** Bonus for reaching a 3-hour mark: +10 at 3 hours, +20 at 6, +30 at 9… ([block] counts from 0). */
fun threeHourBonus(block: Int): Int = 10 * (block + 1)

fun coinsFor(minutes: Int): Int = minutes + (minutes / 30) * 5

private val MONTH_NAMES = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

data class Species(
    val id: Int,
    val name: String,
    val category: Category,
    val palette: Palette,
    val price: Int,
    val milestoneHours: Int,
) {
    val accent get() = Color(palette.accent)
    val seasonal get() = palette.months.isNotEmpty()
    val legendary get() = palette.legendary
    val rare get() = palette.rare
    /** Menu section this plant is listed under. */
    val group get() = palette.name

    fun inSeason(cal: Calendar = Calendar.getInstance()) =
        !seasonal || cal.get(Calendar.MONTH) in palette.months

    fun seasonLabel(): String {
        val m = palette.months.toList()
        return if (m.size == 1) MONTH_NAMES[m.first()] else "${MONTH_NAMES[m.first()]}–${MONTH_NAMES[m.last()]}"
    }
}

private fun months(vararg m: Int): Set<Int> = linkedSetOf(*m.toTypedArray())

private const val REAL = "Real plants"
private const val ORCHARD = "Orchard & woodland"
private const val ALPINE = "Alpine"
private const val DESERT = "Desert"
private const val RAINFOREST = "Rainforest"
private const val PREHISTORIC = "Prehistoric"
private const val CARNIVOROUS = "Carnivorous"
private const val ALCHEMY = "Alchemy"
private const val DREAM = "Dream"
private const val SHADOW = "Shadow"
private const val MUSIC = "Music"
private const val TIME = "Time"
private const val CANDY = "Candy"
private const val DIGITAL = "Digital"
private const val TEXTILE = "Textile"
private const val PRISM = "Prism"
private const val COSMIC = "Cosmic"
private const val SCHOLAR = "Scholar"
private const val OCEAN = "Ocean"
private const val PERFUME = "Perfumery"
private const val PHOTO = "Photography"
private const val ELECTRIC = "Electric"
private const val THEATRE = "Theatre"
private const val JEWELS = "Jewels"
private const val CERAMICS = "Ceramics"
private const val TOYS = "Toys"
private const val WEATHER = "Weather"
private const val BAKERY = "Bakery"
private const val ARCHITECTURE = "Architecture"
private const val NAVIGATION = "Navigation"
private const val GLASS = "Glass"
private const val CATS = "Cat plants"
private const val CELESTIAL = "Celestial"
private const val MAGIC = "Fantastical & magic"
private const val FIRE = "Fire"
private const val WATER = "Water"

private val T = Category.TREE
private val S = Category.SHRUB
private val F = Category.FLOWER

/** One catalogue line. Ids match the sprite files: drawable sp_<id>_<stage>. */
private data class Entry(val id: Int, val name: String, val cat: Category, val group: String, val price: Int, val accent: Long, val months: Set<Int> = emptySet())

private val ENTRIES = listOf(
    // real plants
    Entry(500, "Oak Tree", T, REAL, 0, 0xFF5FA85E),
    Entry(502, "Sunflower", F, REAL, 0, 0xFFF7C531),
    Entry(510, "Lavender", S, REAL, 0, 0xFF9B7FD8),
    Entry(511, "Fern", S, REAL, 0, 0xFF5FA85E),
    Entry(512, "Bamboo", T, REAL, 0, 0xFF8CC66A),
    Entry(513, "Pine Tree", T, REAL, 0, 0xFF4F9467),
    Entry(506, "Saguaro Cactus", S, REAL, 0, 0xFF5EA86A),
    Entry(503, "Wheat", S, REAL, 250, 0xFFE8C860, months(6, 7, 8)),
    Entry(501, "Apple Tree", T, REAL, 300, 0xFFD9373A),
    Entry(504, "Rose Bush", S, REAL, 350, 0xFFE0405A),
    Entry(505, "Strawberry", S, REAL, 300, 0xFFE23D4A, months(4, 5, 6)),
    Entry(514, "Bonsai Juniper", T, REAL, 500, 0xFF5FA05A),
    Entry(515, "Cherry Blossom", T, REAL, 450, 0xFFF7B5CC, months(2, 3, 4)),
    Entry(516, "Sugar Maple", T, REAL, 400, 0xFFE0732E, months(8, 9, 10)),
    // orchard & woodland
    Entry(700, "Elderberry", S, ORCHARD, 350, 0xFF4A3A6A),
    Entry(701, "Pomegranate Tree", T, ORCHARD, 450, 0xFFC8303A),
    Entry(702, "Ginseng", S, ORCHARD, 400, 0xFFD02A2A),
    Entry(703, "Fig Tree", T, ORCHARD, 400, 0xFF7A4A8A),
    Entry(704, "Persimmon Tree", T, ORCHARD, 450, 0xFFF08A2A),
    Entry(705, "Rowan", T, ORCHARD, 400, 0xFFD8402A),
    Entry(706, "Witch Hazel", S, ORCHARD, 350, 0xFFF2C83A),
    // alpine
    Entry(710, "Arctic Poppy", F, ALPINE, 350, 0xFFF7D43A),
    Entry(711, "Moss Campion", S, ALPINE, 300, 0xFFE87AB0),
    Entry(712, "Mountain Heather", S, ALPINE, 350, 0xFFE8A8C8),
    Entry(713, "Edelweiss", F, ALPINE, 450, 0xFFE8EEE0),
    Entry(714, "Alpine Snowbell", F, ALPINE, 400, 0xFF8A6AD0),
    // desert
    Entry(720, "Desert Rose", S, DESERT, 450, 0xFFF07AA0),
    Entry(721, "Century Plant", S, DESERT, 400, 0xFF6A9A9A),
    Entry(722, "Aloe Tree", T, DESERT, 450, 0xFFE0603A),
    Entry(723, "Dragon's Blood Tree", T, DESERT, 650, 0xFFB82A2A),
    Entry(724, "Baobab Tree", T, DESERT, 600, 0xFFB89070),
    Entry(725, "Joshua Tree", T, DESERT, 500, 0xFFA8B860),
    Entry(726, "Welwitschia", S, DESERT, 550, 0xFF7A9A4A),
    Entry(727, "Aloe Vera", S, DESERT, 400, 0xFF6AA06A),
    // rainforest
    Entry(750, "Titan Arum", F, RAINFOREST, 650, 0xFF8A2A4A),
    Entry(751, "Bird of Paradise", F, RAINFOREST, 500, 0xFFF0802A),
    Entry(752, "Banyan Tree", T, RAINFOREST, 650, 0xFF4F8A4A),
    Entry(753, "Bromeliad", F, RAINFOREST, 450, 0xFFE04A5A),
    Entry(754, "Monstera", S, RAINFOREST, 450, 0xFF2F7A4A),
    // prehistoric
    Entry(730, "Tree Fern", T, PREHISTORIC, 550, 0xFF5F9A4A),
    Entry(731, "Lepidodendron", T, PREHISTORIC, 700, 0xFF6A8A4A),
    Entry(732, "Monkey Puzzle Tree", T, PREHISTORIC, 650, 0xFF3F6A3A),
    Entry(733, "Cycad", S, PREHISTORIC, 550, 0xFF4F8A3A),
    Entry(734, "Giant Horsetail", S, PREHISTORIC, 500, 0xFF7AAA5A),
    // carnivorous
    Entry(740, "Butterwort", F, CARNIVOROUS, 400, 0xFF9A6AC8),
    Entry(741, "Venus Flytrap", S, CARNIVOROUS, 550, 0xFFC83A3A),
    Entry(742, "Sundew", S, CARNIVOROUS, 450, 0xFFE87A9A),
    Entry(743, "Cobra Lily", S, CARNIVOROUS, 550, 0xFF8AAA4A),
    // alchemy
    Entry(800, "Philosopher's Tree", T, ALCHEMY, 1100, 0xFFC8302A),
    Entry(801, "Vitriol Fern", S, ALCHEMY, 800, 0xFF6ACF3A),
    Entry(802, "Aura Alembic Shrub", S, ALCHEMY, 950, 0xFF8AB8D8),
    Entry(803, "Flask Root", S, ALCHEMY, 850, 0xFFD8C070),
    Entry(804, "Elixir Lily", F, ALCHEMY, 900, 0xFFF2C84B),
    Entry(805, "Mercury Vine", S, ALCHEMY, 950, 0xFFB8BEC8),
    Entry(806, "Crucible Bloom", F, ALCHEMY, 1000, 0xFFF07A2A),
    // dream
    Entry(810, "Somnus Tree", T, DREAM, 1000, 0xFFA8B0E0),
    Entry(811, "Aurora Fern", S, DREAM, 850, 0xFF8AE0C8),
    Entry(812, "Dream-Mist Willow", T, DREAM, 1000, 0xFF9FD8D0),
    Entry(813, "Cloud-Cotton Sprout", T, DREAM, 850, 0xFFE8EEFF),
    Entry(814, "Slumber Poppy", F, DREAM, 750, 0xFF7A7AD8),
    Entry(815, "Dreamcatcher Vine", S, DREAM, 900, 0xFFC8A880),
    Entry(816, "Pillow Blossom", F, DREAM, 800, 0xFFF4D8E8),
    // shadow
    Entry(820, "Umbral Fern", S, SHADOW, 850, 0xFF4A3A70),
    Entry(821, "Midnight Willow", T, SHADOW, 1000, 0xFF2A2A5A),
    Entry(822, "Abyss Thorn Tree", T, SHADOW, 1000, 0xFF3A2A40),
    Entry(823, "Void Lily", F, SHADOW, 850, 0xFF5A3A90),
    Entry(824, "Shadow-Wisp Vine", S, SHADOW, 900, 0xFF6A4AA0),
    Entry(825, "Obsidian Cactus", S, SHADOW, 950, 0xFF2A2030),
    Entry(826, "Eclipse Blossom", F, SHADOW, 1100, 0xFFF0A030),
    // music
    Entry(830, "Treble Fern", S, MUSIC, 800, 0xFFC8A040),
    Entry(832, "Melody Vine", S, MUSIC, 850, 0xFF6AA04A),
    Entry(833, "Gramophone Bell", F, MUSIC, 900, 0xFFD8A830),
    Entry(834, "Harp Willow", T, MUSIC, 1000, 0xFFC8B060),
    Entry(835, "Trumpet Blossom", F, MUSIC, 900, 0xFFE8B030),
    Entry(836, "Chime Sprout", T, MUSIC, 950, 0xFFB8C0C8),
    Entry(980, "Tuning-Fork Sprout", T, MUSIC, 900, 0xFFB0B8C0),
    Entry(981, "Gong-Disc Bloom", T, MUSIC, 950, 0xFFD8A830),
    Entry(982, "Chime-Cluster Fern", S, MUSIC, 900, 0xFFB8C0C8),
    Entry(983, "Resonance-String Vine", S, MUSIC, 850, 0xFF8A6A40),
    // time
    Entry(840, "Aeon Tree", T, TIME, 1100, 0xFF8AA04A),
    Entry(841, "Time-Loop Clover", S, TIME, 800, 0xFF4AA04A),
    Entry(842, "Epoch Willow", T, TIME, 1000, 0xFFA8B050),
    Entry(843, "Hourglass Bloom", F, TIME, 900, 0xFFD8B070),
    Entry(844, "Sundial Fern", S, TIME, 950, 0xFFC8A050),
    Entry(845, "Pendulum Vine", S, TIME, 900, 0xFFB89040),
    Entry(846, "Chrono Rose", F, TIME, 950, 0xFFE8B8A0),
    // candy
    Entry(850, "Lollipop Sapling", T, CANDY, 700, 0xFFF06A9A),
    Entry(851, "Gumdrop Blossom", T, CANDY, 750, 0xFFF0A040),
    Entry(852, "Cotton Candy Bush", S, CANDY, 700, 0xFFF4B8D0),
    Entry(853, "Candy Cane Vine", S, CANDY, 750, 0xFFE03A3A),
    Entry(854, "Chocolate Bark Tree", T, CANDY, 800, 0xFF6A3A20),
    Entry(855, "Licorice Fern", S, CANDY, 700, 0xFF2A1A1A),
    Entry(856, "Jellybean Bramble", S, CANDY, 750, 0xFFE05AA0),
    // digital
    Entry(860, "Synthwave Cactus", S, DIGITAL, 950, 0xFFF04AD8),
    Entry(861, "Pixel Orchid", F, DIGITAL, 850, 0xFFE070D0),
    Entry(862, "Quantum Data Tree", T, DIGITAL, 1200, 0xFF4AB8F0),
    Entry(863, "Circuit Willow", T, DIGITAL, 1050, 0xFF3ACF9A),
    Entry(864, "Hologram Bloom", F, DIGITAL, 950, 0xFF6AE0F0),
    Entry(865, "Glitch Fern", S, DIGITAL, 900, 0xFF8A6AE0),
    Entry(866, "Fiber-Optic Reed", S, DIGITAL, 900, 0xFF6AC8F0),
    // textile
    Entry(870, "Yarnball Sprout", T, TEXTILE, 950, 0xFFD87A6A),
    Entry(871, "Crochet Fern", S, TEXTILE, 850, 0xFF6A9A5A),
    Entry(872, "Patchwork Willow", T, TEXTILE, 1050, 0xFF8AAA5A),
    Entry(873, "Button-Bloom Briar", S, TEXTILE, 900, 0xFFE06A7A),
    // prism
    Entry(880, "Prism Sprout", T, PRISM, 1100, 0xFFB8D8F0),
    Entry(881, "Kaleidoscope Blossom", T, PRISM, 1050, 0xFFE08AC8),
    Entry(882, "Mirror-Leaf Vine", S, PRISM, 950, 0xFFC0C8D8),
    Entry(883, "Mirage Willow", T, PRISM, 1000, 0xFFB8C8E8),
    // cosmic
    Entry(890, "Gyro Sprout", T, COSMIC, 1000, 0xFFC8A860),
    Entry(891, "Orbital Vine", S, COSMIC, 950, 0xFF6AA05A),
    Entry(893, "Float-Stone Willow", T, COSMIC, 1050, 0xFF7A9A8A),
    // scholar
    Entry(900, "Inkwell Sprout", T, SCHOLAR, 950, 0xFF2A2A3A),
    Entry(901, "Quill Fern", S, SCHOLAR, 900, 0xFF4A4A5A),
    Entry(902, "Parchment Blossom", F, SCHOLAR, 850, 0xFFE0C890),
    Entry(903, "Codex Tree", T, SCHOLAR, 1100, 0xFFC8A060),
    // ocean
    Entry(910, "Coral-Branch Sprout", S, OCEAN, 850, 0xFFE8786A),
    Entry(911, "Sea-Glass Bloom", T, OCEAN, 950, 0xFF6AC8B8),
    Entry(912, "Sea-Foam Fern", S, OCEAN, 800, 0xFFB8DCE0),
    Entry(913, "Kelp-Spire Vine", S, OCEAN, 850, 0xFFB8963A),
    Entry(914, "Pearl-Nacre Willow", T, OCEAN, 1050, 0xFFD8D0E8),
    // perfumery
    Entry(920, "Perfume-Vial Sprout", T, PERFUME, 950, 0xFFB8A0E0),
    Entry(921, "Rosewater Alembic", S, PERFUME, 900, 0xFFE07A8A),
    Entry(922, "Incense-Smoke Vine", S, PERFUME, 850, 0xFF9A8070),
    Entry(923, "Elixir-Flask Fern", S, PERFUME, 900, 0xFF6AC8C8),
    Entry(924, "Vapor-Mist Willow", T, PERFUME, 1000, 0xFF8AC8C0),
    // photography
    Entry(930, "Daguerreotype Sprout", T, PHOTO, 900, 0xFFB8B8B8),
    Entry(931, "Film-Reel Vine", S, PHOTO, 900, 0xFF5A5A5A),
    Entry(932, "Camera-Obscura Bloom", T, PHOTO, 1000, 0xFF8A5A3A),
    Entry(933, "Stereoscope Fern", S, PHOTO, 850, 0xFF5F9A4A),
    Entry(934, "Scrapbook Willow", T, PHOTO, 950, 0xFFE0C8A0),
    // electric
    Entry(940, "Lodestone Sprout", T, ELECTRIC, 850, 0xFF6A6A70),
    Entry(941, "Tesla-Coil Bloom", T, ELECTRIC, 1050, 0xFFB87A4A),
    Entry(942, "Compass-Needle Vine", S, ELECTRIC, 900, 0xFF4A6A5A),
    Entry(943, "Plasma-Globe Fern", S, ELECTRIC, 1000, 0xFFA06AE0),
    Entry(944, "Electromagnet Willow", T, ELECTRIC, 1000, 0xFFC07A4A),
    // theatre
    Entry(950, "Marionette Willow", T, THEATRE, 950, 0xFF8AA05A),
    Entry(951, "Carousel Bloom", T, THEATRE, 1100, 0xFFD8B070),
    Entry(952, "Jester-Bell Bramble", S, THEATRE, 900, 0xFFC8A030),
    Entry(953, "Velvet-Curtain Vine", S, THEATRE, 1000, 0xFFB0202A),
    Entry(954, "Mask-Flora Fern", S, THEATRE, 950, 0xFFD8B860),
    // jewels
    Entry(960, "Filigree Gold Sprout", T, JEWELS, 1100, 0xFFD8B040),
    Entry(961, "Pearl-Oyster Bloom", T, JEWELS, 1000, 0xFFE8E0E8),
    Entry(962, "Ruby-Facet Cactus", S, JEWELS, 950, 0xFFD0202A),
    Entry(963, "Sapphire Vine", S, JEWELS, 1000, 0xFF2A4AD0),
    Entry(964, "Emerald-Fern", S, JEWELS, 950, 0xFF2AB04A),
    // ceramics
    Entry(970, "Porcelain Blossom", T, CERAMICS, 950, 0xFF3A5AB0),
    Entry(971, "Kintsugi Willow", T, CERAMICS, 1050, 0xFFD8B860),
    Entry(972, "Terra-Cotta Sprout", T, CERAMICS, 850, 0xFFC8703A),
    Entry(973, "Mosaic Tile Fern", S, CERAMICS, 900, 0xFF3A8A8A),
    Entry(974, "Majolica Briar", S, CERAMICS, 900, 0xFFD8603A),
    // toys
    Entry(990, "Wind-Up Sprout", T, TOYS, 900, 0xFFC8A040),
    Entry(991, "Dice-Pod Bramble", S, TOYS, 900, 0xFFA06AD0),
    Entry(992, "Domino Fern", S, TOYS, 850, 0xFF3A3A3A),
    Entry(993, "Plush-Cotton Bud", T, TOYS, 850, 0xFFE8DCC8),
    Entry(994, "Puzzle-Piece Willow", T, TOYS, 1000, 0xFF5AA05A),
    // weather
    Entry(1000, "Lightning-Spike Sprout", T, WEATHER, 1050, 0xFF6AC8F0),
    Entry(1001, "Tornado Vine", S, WEATHER, 950, 0xFF8AA0A8),
    Entry(1002, "Hailstone Bush", S, WEATHER, 900, 0xFFA8D0E8),
    Entry(1003, "Rainbow-Mist Fern", S, WEATHER, 1000, 0xFFE08AC8),
    Entry(1004, "Cloud-Cumulus Willow", T, WEATHER, 1050, 0xFFD8E4F0),
    // bakery
    Entry(1010, "Sourdough Sprout", T, BAKERY, 800, 0xFFC8904A),
    Entry(1011, "Croissant Fern", S, BAKERY, 800, 0xFFD8A040),
    Entry(1012, "Pretzel Bramble", S, BAKERY, 750, 0xFFA0602A),
    Entry(1013, "Macaron Bloom", S, BAKERY, 850, 0xFFF0A8C0),
    Entry(1014, "Cinnamon Swirl Willow", T, BAKERY, 900, 0xFFC07A40),
    // architecture
    Entry(1021, "Cottage Moss", S, ARCHITECTURE, 950, 0xFF6A9A4A),
    Entry(1022, "Cathedral Fern", S, ARCHITECTURE, 1100, 0xFFB8B0A0),
    Entry(1023, "Bridge Vine", S, ARCHITECTURE, 1000, 0xFF8A9A6A),
    Entry(1024, "Clock-Tower Willow", T, ARCHITECTURE, 1050, 0xFF7A9A4A),
    // navigation
    Entry(1030, "Compass Rose Sprout", T, NAVIGATION, 900, 0xFFC8A050),
    Entry(1031, "Map-Scroll Vine", S, NAVIGATION, 900, 0xFFE0C890),
    Entry(1032, "Astrolabe Bloom", T, NAVIGATION, 1000, 0xFFC8A050),
    Entry(1033, "Lighthouse Reed", S, NAVIGATION, 950, 0xFFF2C84B),
    // glass
    Entry(1040, "Molten Glass Sprout", T, GLASS, 1000, 0xFFF0A030),
    Entry(1041, "Stained-Glass Rose", F, GLASS, 1100, 0xFFD0303A),
    Entry(1042, "Chandelier Willow", T, GLASS, 1100, 0xFFA8D8F0),
    Entry(1043, "Millefiori Cactus", S, GLASS, 950, 0xFFE06A8A),
    Entry(1044, "Glass-Bead Fern", S, GLASS, 900, 0xFF3A9A8A),
    // cat plants
    Entry(100, "Catnip Whiskers", S, CATS, 700, 0xFF9B7FD8),
    Entry(101, "Purr Cactus", S, CATS, 800, 0xFF5EA86A),
    Entry(102, "Meow Orchid", F, CATS, 1000, 0xFFE07AC0),
    Entry(103, "Kitten Bud", F, CATS, 900, 0xFFF4A7C0),
    Entry(104, "Paw Fern", S, CATS, 800, 0xFF5FA85E),
    Entry(105, "Calico Clover", S, CATS, 700, 0xFFE8A060),
    Entry(106, "Whisker Tree", T, CATS, 1300, 0xFF68AE55),
    // celestial
    Entry(200, "Star Orchid", F, CELESTIAL, 900, 0xFF8AB8F0),
    Entry(202, "Nebula Fern", S, CELESTIAL, 1000, 0xFF8A5AD8),
    Entry(203, "Solar Sunflower", F, CELESTIAL, 1000, 0xFFF2C84B),
    Entry(205, "Cosmic Clover", S, CELESTIAL, 800, 0xFF5A6AE0),
    Entry(206, "Astral Tree", T, CELESTIAL, 1300, 0xFF6A5AD8),
    Entry(201, "Moonbeam Willow", T, CELESTIAL, 1200, 0xFFB8C8F0),
    // fantastical & magic
    Entry(300, "Crystal Bloom", F, MAGIC, 1000, 0xFFB8C8F8),
    Entry(301, "Clockwork Fern", S, MAGIC, 1100, 0xFFC8963A),
    Entry(302, "Mana Vine", S, MAGIC, 900, 0xFF9A6AE0),
    Entry(303, "Lantern Flower", F, MAGIC, 900, 0xFFF2C84B),
    Entry(304, "Frost Thorn", S, MAGIC, 900, 0xFF9FD8F0, months(11, 0, 1)),
    Entry(305, "Whisper Moss", S, MAGIC, 700, 0xFF7DD0A0),
    Entry(306, "Dragon Sprout", S, MAGIC, 1400, 0xFFE0602A),
    Entry(307, "Storm Blossom", T, MAGIC, 1200, 0xFF6A8AC8),
    // fire
    Entry(400, "Ember Rose", F, FIRE, 900, 0xFFE0403A),
    Entry(401, "Pyre Oak", T, FIRE, 1200, 0xFFF07A2A),
    Entry(402, "Flame Lily", F, FIRE, 800, 0xFFFF6A2A),
    Entry(403, "Magma Bloom", F, FIRE, 1000, 0xFFFF7A1E),
    Entry(404, "Ash Vine", S, FIRE, 800, 0xFF8A8088),
    Entry(405, "Cinder Bush", S, FIRE, 900, 0xFFE0602A),
    // water
    Entry(600, "Waterfall Willow", T, WATER, 1200, 0xFF5FC8E8),
    Entry(601, "Bubble Kelp", S, WATER, 700, 0xFF5FB89A),
    Entry(602, "Geyser Fern", S, WATER, 800, 0xFF5FC8D8),
    Entry(603, "Aqua Lily", F, WATER, 900, 0xFF7FD0E8),
    Entry(604, "Wave Orchid", F, WATER, 900, 0xFF4A8AE0),
    Entry(605, "Tide Sprout", S, WATER, 600, 0xFF5FB8A8),
    Entry(606, "Mist Blossom", T, WATER, 1000, 0xFFB8E0F0),
)

/** Prizes for total focus hours (see [MILESTONES]), in unlock order. */
private val LEGENDARY = listOf(
    Entry(204, "Comet Sprout", T, "Legendary", 0, 0xFF8AD8F8),
    Entry(892, "Singularity Bloom", T, "Legendary", 0, 0xFF4A3A6A),
    Entry(406, "Phoenix Fern", S, "Legendary", 0, 0xFFFF8A3A),
)

object SpeciesCatalog {
    val all: List<Species> =
        ENTRIES.map { e -> Species(e.id, e.name, e.cat, Palette(e.group, e.accent, e.months, rare = e.group != REAL), e.price, 0) } +
            LEGENDARY.map { e ->
                val m = MILESTONES.first { it.speciesId == e.id }
                Species(e.id, e.name, e.cat, Palette(e.group, e.accent, milestone = true, legendary = true, rare = true), 0, m.hours)
            }
    private val index = all.associateBy { it.id }

    const val STARTER = 500
    /** Free from the start: Oak Tree, Sunflower, Lavender, Fern, Bamboo, Pine Tree and Saguaro Cactus. */
    val STARTERS: Set<Int> get() = linkedSetOf(500, 502, 510, 511, 512, 513, 506)
    fun byId(id: Int): Species = index[id] ?: index.getValue(STARTER)
}
