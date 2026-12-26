package ru.arc.fishing

import com.google.gson.JsonParser
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

class FishingPackTest {
    private val root = File("resourcepack/assets/arc")
    private fun json(name: String) = JsonParser.parseString(root.resolve(name).readText()).asJsonObject

    @Test
    fun `every bitmap glyph resolves to a visible cell and the two fonts cover all sheets`() {
        val sheets = mutableSetOf<File>()
        for (font in listOf("fishing", "fishing_reel")) {
            val codes = mutableSetOf<Int>()
            for (provider in json("font/$font.json")["providers"].asJsonArray) {
                val bitmap = provider.asJsonObject
                assertEquals("bitmap", bitmap["type"].asString)
                val path = bitmap["file"].asString
                assertTrue(path.startsWith("arc:font/fishing/"))
                val file = root.resolve("textures/" + path.removePrefix("arc:"))
                sheets.add(file)
                val image = ImageIO.read(file)
                val rows = bitmap["chars"].asJsonArray.map { it.asString.codePoints().toArray() }
                val columns = rows.first().size
                assertEquals(0, image.width % columns)
                assertEquals(0, image.height % rows.size)
                val w = image.width / columns
                val h = image.height / rows.size
                for ((y, row) in rows.withIndex()) {
                    assertEquals(columns, row.size)
                    for ((x, code) in row.withIndex()) {
                        assertTrue(codes.add(code), "Glyph $code occurs twice in $font")
                        assertTrue((0 until h).any { dy ->
                            (0 until w).any { dx -> image.getRGB(x * w + dx, y * h + dy) ushr 24 != 0 }
                        }, "$file has an invisible cell at $x,$y")
                    }
                }
            }
        }
        assertEquals(root.resolve("textures/font/fishing").listFiles()!!.filter { it.extension == "png" }.toSet(), sheets)
    }

    @Test
    fun `atlas inlays match the caption advances and guide lines join every nine pixels`() {
        val sheets = json("font/fishing.json")["providers"].asJsonArray.map { it.asJsonObject }
            .associateBy { it["file"].asString.substringAfterLast('/') }
        assertEquals(17, sheets.getValue("atlas_sign.png")["ascent"].asInt)
        // The text origin is 4px below the viewport edge, with the baseline another 7px down.
        for (sheet in listOf("atlas_table.png", "atlas_card.png", "atlas_paper.png")) {
            assertEquals(4 + 7, sheets.getValue(sheet)["ascent"].asInt, sheet)
        }
        assertEquals(14, 4 + 7 - sheets.getValue("atlas_meter.png")["ascent"].asInt)
        val table = sheets.getValue("atlas_table.png")
        assertEquals("\uE1E0\uE1E1", table["chars"].asJsonArray.single().asString)
        val header = ImageIO.read(root.resolve("textures/font/fishing/atlas_table.png"))
        assertEquals(2 * AtlasArt.HALF + 2, header.width)
        assertEquals(36, header.height)
        val index = sheets.getValue("atlas_index.png")
        assertEquals(18, index["height"].asInt)
        assertEquals(13, index["ascent"].asInt)
        val points = index["chars"].asJsonArray.map { it.asString.single().code }
        assertEquals((0xE1D0..0xE1DB).toList(), points)
        val cells = ImageIO.read(root.resolve("textures/font/fishing/atlas_index.png"))
        assertEquals(points.size * 18, cells.height)
        for ((i, point) in points.withIndex()) {
            val cell = cells.getSubimage(0, i * 18, cells.width, 18)
            fun visible(x: Int, y: Int) = cell.getRGB(x, y) ushr 24 != 0
            val right = (0 until cell.width).last { x -> (0 until 18).any { visible(x, it) } }
            val hint = "U+${point.toString(16)}"
            assertEquals(if (point < 0xE1D8) AtlasArt.HALF - 1 else 249, right + 2, hint)
            if (point >= 0xE1D8) {
                val ink = (0 until 18).filter { visible(0, it) }
                val first = if (point == 0xE1D8) 2 else 5
                val last = if (point == 0xE1DB) 17 else 13
                assertEquals((first..last).toList(), ink, hint)
                if (point == 0xE1D8) assertEquals(0, 4 + 7 - index["ascent"].asInt + ink.first())
            }
        }
    }

    @Test
    fun `beer has the same advance on both baselines and keeps the flag intact`() {
        val icons = json("font/fishing.json")["providers"].asJsonArray.map { it.asJsonObject }
            .filter { it["file"].asString.endsWith("/atlas_icons.png") }
        val sheet = ImageIO.read(root.resolve("textures/font/fishing/atlas_icons.png"))
        assertEquals(10 * 18, sheet.height)
        assertEquals(listOf(13, 10), icons.map { it["ascent"].asInt })
        for ((i, base) in listOf(0xE170, 0xE181).withIndex()) {
            val rows = icons[i]["chars"].asJsonArray.map { it.asString.single().code }
            assertEquals((base..base + 9).toList(), rows)
        }
        val right = (0 until sheet.width).last { x -> (162 until 180).any { sheet.getRGB(x, it) ushr 24 != 0 } }
        assertEquals(19, right + 2)
        assertEquals(0xE175, AtlasArt.FLAG)
        assertEquals(0xE179, AtlasArt.baitIcon(Bait.BEER))
    }

    @Test
    fun `every hidden species has the same outline as its colour illustration`() {
        fun mask(image: BufferedImage, x: Int, y: Int) = List(24 * 18) { i ->
            image.getRGB(x + i % 24, y + i / 24) ushr 24
        }
        val fish = ImageIO.read(root.resolve("textures/font/fishing/fish.png"))
        val pig = ImageIO.read(root.resolve("textures/font/fishing/skoren.png"))
        for (species in Species.entries) {
            val special = species == Species.SKOREN
            val sheet = if (special) pig else fish
            val x = if (special) 0 else (species.ordinal % 8) * 24
            val y = if (special) 0 else (species.ordinal / 8) * 18
            assertEquals(mask(sheet, x, y), mask(sheet, x, y + sheet.height / 2), species.id)
        }
        val model = json("items/fishing/skoren.json")["model"].asJsonObject["model"].asString
        assertEquals("arc:item/fishing/skoren", model)
        val layer = json("models/" + model.removePrefix("arc:") + ".json")["textures"].asJsonObject["layer0"].asString
        val sprite = ImageIO.read(root.resolve("textures/" + layer.removePrefix("arc:") + ".png"))
        assertEquals(24, sprite.width)
        assertEquals(24, sprite.height)
    }
}
