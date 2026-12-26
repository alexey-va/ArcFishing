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
