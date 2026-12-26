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
    fun `four real buttons per page and a single trophy on the last page`() {
        val first = menu.catalogue(fresh, -1)
        assertEquals(2, first.columns)
        assertEquals(listOf("fish_0", "pin_0", "fish_1", "pin_1", "fish_2", "pin_2", "fish_3", "pin_3",
            "gear", "previous", "learn", "next"), first.ids())
        val middle = menu.catalogue(fresh, 2)
        assertEquals(first.ids().takeLast(4), middle.ids().takeLast(4))
        assertEquals("fishing.atlas", middle.id)
        assertTrue(middle.buttons.none { it.closeDialogBeforeAction })
        val last = menu.catalogue(fresh, Int.MAX_VALUE)
        assertEquals(listOf("fish_16", "pin_16", "gear", "previous", "learn", "next"), last.ids())
        assertTrue(last.title.plain().contains("5 / 5"))
        assertTrue(first.buttons.single { it.id.value == "previous" }.label.plain().contains("5"))
        assertTrue(last.buttons.last().label.plain().contains("1"))
    }

    @Test
    fun `all species use their own white sprites with names places and records aligned inside the hit area`() {
        for (view in listOf(fresh, caught)) {
            val known = view.journal.isNotEmpty()
            val rows = (0..4).flatMap { page -> menu.catalogue(view, page).buttons.filter { it.id.value.startsWith("fish_") } }
            assertEquals(Species.entries.size, rows.size)
            for ((fish, row) in Species.entries.zip(rows)) {
                assertEquals(250, row.width)
                val sprite = when {
                    fish == Species.SKOREN -> if (known) 0xE140 else 0xE141
                    else -> (if (known) 0xE100 else 0xE110) + fish.ordinal
                }
                val art = row.label.children().filter { it.font()?.asString() == "arc:fishing" }
                assertEquals(listOf(if (known) 0xE120 else 0xE121, sprite), art.map { it.plain().single().code })
                assertTrue(art.all { it.color() == WHITE && it.shadowColor() == ShadowColor.none() })
                val positions = mutableMapOf<String, Int>()
                var x = 0
                for (part in row.label.children()) {
                    val content = (part as TextComponent).content()
                    positions[content] = x
                    x += when (part.font()?.asString()) {
                        "arc:fishing" -> if (content.single().code in 0xE120..0xE121) 249 else 25
                        "arc:dialog_ui" -> content.codePoints().map { point ->
                            if (point >= 0xF9F10) -(1 shl (point - 0xF9F10)) else 1 shl (point - 0xF9F00)
                        }.sum()
                        else -> requireNotNull(DialogTextLayout.naturalWidth(part))
                    }
                }
                assertEquals(246, x)
                assertEquals(5, positions[sprite.toChar().toString()])
                assertEquals(37, positions[view.name(fish)])
                assertEquals(128, positions[fish.spot.title])
                val best = if (known) formatLength(fish.maxCm * 10 - 1) else "—"
                assertEquals(232, positions.getValue(best) + requireNotNull(DialogTextLayout.naturalWidth(Component.text(best))))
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
        val last = menu.catalogue(view, 4)
        assertEquals("Вид 17  ·  Камыши  ·  — ›", last.buttons.first().label.plain())
        assertFalse(last.body.single().text.plain().contains("Скорен"))
        assertTrue(last.body.single().text.plain().contains("Цель — Вид 17"))
        val card = menu.detail(caught.copy(packed = false), Species.SKOREN)
        assertEquals("Скорен · рыба-свинья", card.title.plain())
        assertEquals("Рекорд  74,9 см\nКамыши  ·  Тесто", card.body.single().text.plain())
        val hint = card.buttons.single { it.id.value == "learn" }.tooltip.plain()
        for (fact in listOf("Поймано 17", "тесто у тростника или кувшинки", "Трофей", "Матео его не принимает")) {
            assertTrue(hint.contains(fact), fact)
        }
        assertFalse(hint.contains(Bite.NORMAL.title))
        assertTrue(menu.tips(caught, Species.TUNA).body.single().text.plain().contains(Bite.DAWN.title))
        val guide = menu.guide(view).body.single().text.plain()
        assertTrue(guide.contains("ЛКМ или ПКМ"))
        assertFalse(guide.contains("🂡"))
        assertTrue(guide.contains("●"))
        val illustrated = menu.guide(fresh).body.single().text.plain()
        for (marker in listOf("поплавок", "бегунок", "стрелку")) assertTrue(illustrated.contains(marker))
        assertFalse(illustrated.contains("●"))
        assertTrue(guide.lines().count { it.isNotBlank() } <= 10)
        assertTrue(guide.contains("Отмена — смените слот"))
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
        val unavailable = menu.catalogue(fresh.copy(ready = false), 0)
        assertTrue("refresh" in unavailable.ids())
        assertFalse(unavailable.body.single().text.plain().contains("Открыто"))
        assertTrue(unavailable.body.single().text.plain().contains("недоступна"))
        assertTrue(unavailable.buttons.first().label.plain().contains("…"))
    }

    @Test
    fun `native atlas sheets fit 320 by 240 and plain sheets never require a resource pack`() {
        val states = listOf(
            caught.copy(target = Species.GOLD, canToggle = true), fresh,
            fresh.copy(supported = false), fresh.copy(ready = false),
            fresh.copy(busy = true), fresh.copy(enabled = false, canToggle = true),
        )
        for (packed in listOf(true, false)) for (state in states) {
            val view = state.copy(packed = packed)
            val screens = (0..4).map { menu.catalogue(view, it) } + Species.entries.flatMap {
                listOf(menu.detail(view, it), menu.tips(view, it))
            } + menu.gear(view) + menu.guide(view)
            for (screen in screens) {
                val rows = screen.buttons.chunked(screen.columns)
                val lines = screen.body.single().text.plain().split('\n')
                val height = 8 + 9 * lines.size + if (rows.isEmpty()) 0 else 10 + 22 * rows.size - 2
                assertTrue(height <= 174, "${screen.id} requires $height vertical pixels between the native header and footer")
                for (row in rows) assertTrue(row.sumOf { it.width } + 2 * row.lastIndex <= 300)
                val labels = listOf(screen.title, screen.body.single().text) + screen.buttons.map { it.label }
                if (packed) {
                    assertTrue(labels.all { it.plain().any { ch -> ch.code in 0xE100..0xE1C1 } }, screen.id)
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
                    assertTrue(details.contains((AtlasArt.BAIT + fish.bait.ordinal).toChar()))
                }
                if (!known) for (screen in listOf(card, tips)) {
                    val content = screen.title.plain() + screen.externalTitle.plain() + screen.body.single().text.plain() +
                        screen.buttons.joinToString { it.label.plain() + it.tooltip.plain() }
                    assertFalse(content.contains(fish.title) || content.contains("рыба-свинья"), content)
                }
                assertEquals(4, help.lines().size)
                if (fish == Species.SKOREN) {
                    assertTrue(help.contains("тесто у тростника или кувшинки"))
                    assertTrue(help.contains("Трофей"))
                } else assertTrue(help.contains(fish.bite.title))
            }
        }
    }

    private fun Component.plain() = PlainTextComponentSerializer.plainText().serialize(this)
    private fun PaperDialogScreen.ids() = buttons.map { it.id.value }
}
