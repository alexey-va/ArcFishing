package ru.arc.fishing

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.format.NamedTextColor.WHITE
import net.kyori.adventure.text.format.ShadowColor
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import ru.arc.paper.menu.DialogTextLayout
import ru.arc.paper.menu.PaperDialogButton
import ru.arc.paper.menu.PaperDialogRuntime
import ru.arc.paper.menu.PaperDialogScreen
import ru.arc.paper.testing.MockBukkitTestRuntime

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AtlasMenuTest {
    private lateinit var paper: MockBukkitTestRuntime
    private lateinit var runtime: PaperDialogRuntime
    private lateinit var menu: AtlasMenu
    private val fresh = AtlasView(emptyMap(), null, Bait.NONE, enabled = true, supported = true,
        spot = Spot.POND, packed = true, ready = true, canToggle = false)
    private val caught = fresh.copy(journal = Species.entries.associate { fish ->
        fish.id to JournalEntry(17, fish.maxCm * 10 - 1, 100, fish.spot.title, 200)
    })

    @BeforeAll
    fun start() {
        paper = MockBukkitTestRuntime.open()
        runtime = PaperDialogRuntime(paper.createSimplePlugin("FishingAtlasTest"))
        menu = AtlasMenu(runtime, { fresh }, { _, _ -> error("selection during preview") },
            { _, _ -> error("bait change during preview") }, { error("mode change during preview") })
    }

    @AfterAll
    fun stop() {
        try { runtime.close() } finally { paper.close() }
    }

    @Test
    fun `eight rows per page with only adjacent turns and a separate trophy`() {
        assertEquals(3, atlasPageCount)
        assertEquals(Species.entries, (0 until atlasPageCount).flatMap(::atlasPage))
        val first = menu.catalogue(fresh, -1)
        assertEquals(2, first.columns)
        assertEquals((0..7).flatMap { listOf("fish_$it", "pin_$it") } +
            listOf("gear", "learn", "fill_previous", "next"), first.ids())
        val middle = menu.catalogue(fresh, 1)
        assertEquals(listOf("gear", "learn", "previous", "next"), middle.ids().takeLast(4))
        assertEquals("fishing.atlas", middle.id)
        assertTrue(middle.buttons.none { it.closeDialogBeforeAction })
        val last = menu.catalogue(fresh, Int.MAX_VALUE)
        assertEquals(listOf("fish_16", "pin_16", "gear", "learn", "previous", "fill_next"), last.ids())
        assertTrue(last.title.plain().contains("3 / 3"))
        for (page in 0..2) for (packed in listOf(true, false)) for (state in listOf(
            fresh, fresh.copy(supported = false), fresh.copy(ready = false),
        )) {
            val buttons = menu.catalogue(state.copy(packed = packed), page).buttons
            assertTrue(buttons.all { it.width == 143 })
            for ((index, button) in buttons.takeLast(2).withIndex()) {
                val previous = index == 0
                val id = if (previous) "previous" else "next"
                val target = page + if (previous) -1 else 1
                if (target !in 0..2) {
                    assertEquals("fill_$id", button.id.value)
                    assertEquals(Component.empty(), button.tooltip)
                    assertEquals(if (packed) AtlasArt.landscape else Component.empty(), button.label)
                    assertTrue(button.onClick === PaperDialogButton.decoration(
                        button.id, button.label, button.width).onClick)
                } else {
                    assertEquals(id, button.id.value)
                    assertTrue(button.label.plain().contains("Страница ${target + 1}"))
                    if (packed) assertTrue(button.label.plain().contains(
                        (if (previous) AtlasArt.PREVIOUS else AtlasArt.NEXT).toChar()))
                }
            }
        }
    }

    @Test
    fun `full pages scroll at small scale and the trophy portrait stays hidden until caught`() {
        for (packed in listOf(true, false)) for (state in listOf(
            fresh, caught, fresh.copy(ready = false), caught.copy(target = Species.SKOREN), fresh.copy(supported = false),
        )) {
            val view = state.copy(packed = packed)
            val sheets = (0..2).map { menu.catalogue(view, it) }
            val known = Species.SKOREN.id in view.journal
            for ((page, sheet) in sheets.withIndex()) {
                val body = sheet.body.single().text.plain()
                val rows = sheet.buttons.chunked(sheet.columns)
                // Native 20 px controls with a 2 px gap. At 320×240 the content viewport is 174 px.
                val height = 8 + 9 * body.lines().size + 10 + 22 * rows.size - 2
                val fullHeight = if (packed || view.target != null) 254 else 245
                assertEquals(if (page < 2) fullHeight else fullHeight - 91, height)
                if (page < 2) {
                    assertFalse(body.contains('\uE196'))
                    continue
                }
                assertTrue(body.contains("Трофей") && body.contains("до 75 см"))
                if (!known) assertFalse(body.contains("Скорен") || body.contains("рыба-свинья"))
                if (packed) {
                    assertTrue(body.contains(if (known) '\uE1C0' else '\uE1C1'))
                    assertFalse(body.contains(if (known) '\uE1C1' else '\uE1C0'))
                    assertTrue(body.contains("на пиво"))
                    assertTrue(body.contains('\uE18A'))
                    assertTrue(body.lines()[7].startsWith('\uE1E0'))
                } else {
                    assertTrue(body.contains("Только пиво") && body.contains("Погоня"))
                }
            }
        }
    }

    @Test
    fun `all species use their own white sprites with names places and records aligned inside the hit area`() {
        for (view in listOf(fresh, caught)) {
            val known = view.journal.isNotEmpty()
            val rows = (0..2).flatMap { page -> menu.catalogue(view, page).buttons.filter { it.id.value.startsWith("fish_") } }
            assertEquals(Species.entries.size, rows.size)
            for ((fish, row) in Species.entries.zip(rows)) {
                assertEquals(143, row.width)
                val sprite = when {
                    fish == Species.SKOREN -> if (known) 0xE140 else 0xE141
                    else -> (if (known) 0xE100 else 0xE110) + fish.ordinal
                }
                val art = row.label.children().filter { it.font()?.asString() == "arc:fishing" }
                assertEquals(listOf(if (known) 0xE1D0 else 0xE1D1, sprite), art.map { it.plain().single().code })
                assertTrue(art.all { it.color() == WHITE && it.shadowColor() == ShadowColor.none() })
                val (positions, end) = row.label.positioned()
                assertEquals(row.width - 4, end)
                assertEquals(5, positions[sprite.toChar().toString()])
                assertEquals(37, positions[view.name(fish)])
                assertEquals(129, positions["›"])
                val nameWidth = requireNotNull(DialogTextLayout.naturalWidth(Component.text(view.name(fish))))
                assertTrue(37 + nameWidth < 129)
                val facts = menu.catalogue(view, fish.ordinal / ATLAS_PAGE_SIZE).buttons.single { it.id.value == "pin_${fish.ordinal}" }
                val (right, rightEnd) = facts.label.positioned()
                assertEquals(facts.width - 4, rightEnd)
                val best = if (known) formatLength(fish.maxCm * 10 - 1) else "—"
                assertEquals(23, right.getValue(fish.spot.title) + width(fish.spot.title) / 2)
                assertEquals(76, right.getValue(best) + width(best) / 2)
                assertTrue(right.getValue(best) + width(best) < 106)
                assertEquals(106, right.getValue(AtlasArt.PIN.toChar().toString()))
                if (known) assertTrue(row.tooltip.plain().contains("Поймано 17"))
                else {
                    assertFalse(row.label.plain().contains(fish.title))
                    assertEquals(fish.clue, row.tooltip.plain())
                }
            }
        }
    }

    @Test
    fun `plain client still sees the clue and exact record without font glyphs`() {
        val view = fresh.copy(packed = false, target = Species.SKOREN)
        val last = menu.catalogue(view, 2)
        assertEquals("Вид 17 ›", last.buttons.first().label.plain())
        assertEquals("Камыши · — · Снять", last.buttons[1].label.plain())
        assertFalse(last.body.single().text.plain().contains("Скорен"))
        assertTrue(last.body.single().text.plain().contains("Цель — Вид 17"))
        val card = menu.detail(caught.copy(packed = false), Species.SKOREN)
        assertEquals("Скорен · рыба-свинья", card.title.plain())
        assertEquals("Рекорд  74,9 см\nКамыши  ·  Пиво", card.body.single().text.plain())
        val hint = card.buttons.single { it.id.value == "learn" }.tooltip.plain()
        for (fact in listOf("Поймано 17", "пиво у тростника или кувшинки", "Трофей", "Матео его не принимает")) {
            assertTrue(hint.contains(fact), fact)
        }
        assertFalse(hint.contains(Bite.NORMAL.title))
        assertTrue(menu.tips(caught, Species.TUNA).body.single().text.plain().contains(Bite.DAWN.title))
    }

    @Test
    fun `guide lines carry their own backplate and each mouse action has just one legend`() {
        for (packed in listOf(true, false)) {
            val view = fresh.copy(packed = packed)
            val guide = menu.guide(view)
            val places = menu.places(view)
            val games = menu.games(view)
            assertEquals(listOf("places", "games"), guide.ids())
            assertEquals(listOf("gear"), places.ids())
            assertTrue(menu.places(view.copy(supported = false)).buttons.isEmpty())
            val start = guide.body.single().text.plain()
            val water = places.body.single().text.plain()
            val rules = games.body.single().text.plain()
            for (fact in listOf("обычную удочку", "основную руку", "ячейку", "Клюёт!", "смените слот")) {
                assertTrue(start.contains(fact), fact)
            }
            for (fact in listOf("спавне", "Выживании", "приманка", "до заброса", "тесто", "червя")) {
                assertTrue(water.contains(fact), fact)
            }
            for (fact in listOf("Подсечка", "Натяжение", "Погоня", "рывке", "вправо", "влево")) {
                assertTrue(rules.contains(fact), fact)
            }
            if (packed) {
                assertEquals(1, start.count { it == '\uE53C' })
                assertEquals(1, rules.count { it == '\uE53B' })
                assertEquals(1, rules.count { it == '\uE53C' })
                for (word in listOf("ПКМ", "ЛКМ", "🂡", "🂠")) assertFalse((start + rules).contains(word))
                for (marker in listOf("поплавок", "бегунок", "стрелку")) assertTrue(rules.contains(marker))
                for (screen in listOf(guide, places, games)) {
                    val lines = screen.body.single().text.plain().lines()
                    assertEquals(0xE1D8, lines.first().first().code)
                    assertEquals(0xE1DB, lines.last().first().code)
                    for (line in lines) {
                        assertEquals(1, line.count { it.code in 0xE1D8..0xE1DB })
                        val caption = line.filter { it.code !in 0xE1D8..0xE1DB }.codePoints()
                            .filter { it !in 0xF9F00..0xF9F1F }.toArray().let { String(it, 0, it.size) }
                        val limit = if (line.first().code == 0xE1D8 || line.first().code == 0xE1DA) 128 else 232
                        assertTrue(width(caption) <= limit, caption)
                    }
                }
            } else {
                assertTrue(start.contains("ПКМ"))
                assertTrue(rules.contains("ЛКМ или ПКМ"))
                assertTrue(rules.contains("●"))
            }
        }
    }

    @Test
    fun `world access and vanilla fishing keep unavailable controls out of the grid`() {
        val readonly = fresh.copy(supported = false)
        val spectator = menu.catalogue(readonly, 0)
        assertFalse("gear" in spectator.ids())
        assertFalse(spectator.ids().any { it.startsWith("pin_") })
        assertTrue("game_0" in spectator.ids())
        assertTrue(spectator.body.single().text.plain().contains('\uE194'))
        assertEquals(listOf("learn"), menu.detail(readonly, Species.TUNA).ids())
        assertEquals(emptyList<String>(), menu.gear(readonly).ids())
        val cast = menu.gear(fresh.copy(busy = true, canToggle = true))
        assertTrue(cast.buttons.isEmpty())
        assertTrue(cast.body.single().text.plain().contains("Закончите заброс"))
        assertEquals(listOf("mode"), menu.gear(fresh.copy(enabled = false, canToggle = true)).ids())
        assertEquals(Bait.entries.map { "bait_${it.ordinal}" }, menu.gear(fresh).ids())
        assertTrue(menu.gear(fresh).buttons.first().label.plain().contains("✔ Без наживки"))
        val gear = menu.gear(fresh.copy(bait = Bait.BEER, canToggle = true))
        assertEquals(2, gear.columns)
        assertEquals((0..5).map { "bait_$it" } + "mode", gear.ids())
        assertTrue(gear.buttons.take(6).all { it.width == AtlasArt.HALF })
        assertTrue(gear.buttons[5].label.plain().contains("✔ Пиво"))
        assertTrue(gear.buttons[5].label.plain().contains('\uE179'))
        assertTrue(gear.buttons[2].label.plain().contains('\uE172'))
        assertEquals(AtlasArt.ROW, gear.buttons.last().width)
        val unavailable = menu.catalogue(fresh.copy(ready = false), 0)
        assertTrue("refresh" in unavailable.ids())
        assertFalse(unavailable.body.single().text.plain().contains("Открыто"))
        assertTrue(unavailable.body.single().text.plain().contains("недоступна"))
        for (record in unavailable.buttons.filter { it.id.value.startsWith("pin_") }) {
            assertTrue(record.label.plain().contains("…"), record.id.value)
        }
    }

    @Test
    fun `native height measurement never splits the two halves of the lake`() {
        // In 26.3 the second pass wraps at the longest line's actual advance.
        // Without the bitmap gap it sees 144 + 145 > 288 and adds a third line.
        for (view in listOf(fresh, caught, fresh.copy(ready = false), caught.copy(supported = false))) {
            val first = menu.catalogue(view, 0).body.single().text.plain().lines()
            val last = menu.catalogue(view, 2).body.single().text.plain().lines()
            assertEquals(2, first.size)
            assertEquals(9, last.size)
            val lines = first + last
            for (line in lines) {
                var cursor = 0
                var peak = 0
                for (cp in line.codePoints().toArray()) {
                    cursor += when (cp) {
                        0xE1E0, 0xE1E1 -> 145
                        0xE180 -> 5
                        in 0xE181..0xE18A -> 19
                        0xE194 -> 32
                        0xE195 -> 87
                        0xE196 -> 249
                        0xE1C0, 0xE1C1 -> 73
                        in 0xF9F00..0xF9F1F -> spacer(cp)
                        else -> DialogTextLayout.glyphWidth(cp.toChar())
                    }
                    peak = maxOf(peak, cursor)
                }
                assertEquals(289, cursor)
                assertTrue(peak <= cursor)
            }
        }
    }

    @Test
    fun `only long lists scroll at 320 by 240 and plain sheets never require a resource pack`() {
        val states = listOf(
            caught.copy(target = Species.GOLD, canToggle = true), fresh,
            fresh.copy(supported = false), fresh.copy(ready = false),
            fresh.copy(busy = true), fresh.copy(enabled = false, canToggle = true),
        )
        for (packed in listOf(true, false)) for (state in states) {
            val view = state.copy(packed = packed)
            val screens = (0..2).map { menu.catalogue(view, it) } + Species.entries.flatMap {
                listOf(menu.detail(view, it), menu.tips(view, it))
            } + listOf(menu.gear(view), menu.guide(view), menu.places(view), menu.games(view))
            for (screen in screens) {
                val rows = screen.buttons.chunked(screen.columns)
                val lines = screen.body.single().text.plain().split('\n')
                val height = 8 + 9 * lines.size + if (rows.isEmpty()) 0 else 10 + 22 * rows.size - 2
                val budget = if (screen.id == "fishing.atlas" && rows.size == 10) 254 else 174
                assertTrue(height <= budget, "${screen.id} requires $height vertical pixels between the native header and footer")
                // Minecraft's GridLayout uses the maximum width of each column across full rows.
                if (rows.isNotEmpty()) {
                    val full = rows.filter { it.size == screen.columns }
                    val columns = (0 until screen.columns).sumOf { column -> full.maxOf { it[column].width } }
                    if (rows.last().size < screen.columns) assertTrue(rows.last().single().width <= 300)
                    assertTrue(columns + 2 * (screen.columns - 1) <= 300, screen.id)
                }
                val labels = listOf(screen.title, screen.body.single().text) + screen.buttons.map { it.label }
                if (packed) {
                    assertTrue(labels.all { it == AtlasArt.landscape || it.plain().any { ch -> ch.code in 0xE100..0xE1E1 } }, screen.id)
                    val heading = screen.title.children().single { it.font()?.asString() == "arc:h3" }
                    val width = requireNotNull(DialogTextLayout.naturalWidth(heading))
                    val (positions, advance) = screen.title.positioned()
                    val left = positions.getValue(heading.plain())
                    assertEquals(127, left + width / 2)
                    assertEquals(254, advance)
                    assertTrue(left > 60 && left + width <= 193, "Title touches the inlay stars: ${heading.plain()}")
                    assertTrue(labels.drop(1).none { it.children().any { child -> child.font()?.asString() == "arc:h3" } })
                    if (screen.id == "fishing.species") {
                        assertEquals(10, lines.size)
                        assertTrue(lines.first().contains('\uE196'))
                        assertTrue(lines.first().any { it.code in 0xE1A0..0xE1C1 })
                        assertTrue(lines.count { line -> line.any(Char::isLetterOrDigit) } <= 3)
                    }
                } else {
                    assertFalse(labels.any { label ->
                        label.plain().codePoints().anyMatch { Character.getType(it) == Character.PRIVATE_USE.toInt() }
                    })
                    for (button in screen.buttons) {
                        val width = requireNotNull(DialogTextLayout.naturalWidth(button.label))
                        assertTrue(width <= button.width - 4, "${button.id} overflows its hit area by ${width - button.width + 4}")
                    }
                }
            }
        }
        val goal = menu.catalogue(caught.copy(target = Species.GOLD), 0).buttons.single { it.id.value == "pin_2" }
        assertTrue(goal.label.plain().contains('\uE161'))
        assertTrue(goal.tooltip.plain().contains("Снять цель"))
    }

    @Test
    fun `cards keep the catch in focus and offer the right rules without revealing a hidden fish`() {
        for (packed in listOf(true, false)) for (state in listOf(caught, fresh, fresh.copy(ready = false))) {
            val view = state.copy(packed = packed)
            val known = view.journal.isNotEmpty()
            for (fish in Species.entries) {
                val card = menu.detail(view, fish)
                val details = card.body.single().text.plain()
                val tips = menu.tips(view, fish)
                val help = tips.body.single().text.plain()
                assertEquals(listOf("target", "gear", "learn"), card.ids())
                assertEquals("fishing.tips", tips.id)
                assertEquals(listOf("learn"), tips.ids())
                assertTrue(details.contains(fish.bait.title) && details.contains(fish.spot.title))
                assertTrue(details.contains(if (known) formatLength(fish.maxCm * 10 - 1) else if (view.ready) "—" else "…"))
                assertFalse(details.contains("Поймано") || details.contains("Клик") || details.contains("Матео"))
                if (packed) {
                    val sprite = if (fish == Species.SKOREN) (if (known) 0xE1C0 else 0xE1C1)
                        else (if (known) 0xE1A0 else 0xE1B0) + fish.ordinal
                    assertTrue(details.contains(sprite.toChar()))
                    assertTrue(details.contains(AtlasArt.baitIcon(fish.bait).toChar()))
                }
                if (!known) for (screen in listOf(card, tips)) {
                    val content = screen.title.plain() + screen.externalTitle.plain() + screen.body.single().text.plain() +
                        screen.buttons.joinToString { it.label.plain() + it.tooltip.plain() }
                    assertFalse(content.contains(fish.title) || content.contains("рыба-свинья"), content)
                }
                assertEquals(4, help.lines().size)
                if (fish == Species.SKOREN) {
                    assertTrue(help.contains("пиво у тростника или кувшинки"))
                    assertTrue(help.contains("Трофей"))
                } else assertTrue(help.contains(fish.bite.title))
            }
        }
    }

    private fun width(value: String) = requireNotNull(DialogTextLayout.naturalWidth(Component.text(value)))

    private fun Component.positioned(): Pair<Map<String, Int>, Int> {
        val positions = mutableMapOf<String, Int>()
        var x = 0
        for (part in children()) {
            val content = (part as TextComponent).content()
            positions[content] = x
            x += when (part.font()?.asString()) {
                "arc:fishing" -> when (content.single().code) {
                    0xE150 -> 255
                    in 0xE1D0..0xE1D7 -> 142
                    in 0xE160..0xE161 -> 35
                    else -> 25
                }
                "arc:dialog_ui" -> content.codePoints().map(::spacer).sum()
                else -> requireNotNull(DialogTextLayout.naturalWidth(part))
            }
        }
        return positions to x
    }

    private fun spacer(point: Int) =
        if (point >= 0xF9F10) -(1 shl (point - 0xF9F10)) else 1 shl (point - 0xF9F00)

    private fun Component.plain() = PlainTextComponentSerializer.plainText().serialize(this)
    private fun PaperDialogScreen.ids() = buttons.map { it.id.value }
}
