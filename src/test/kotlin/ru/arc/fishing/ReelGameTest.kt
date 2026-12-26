package ru.arc.fishing

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.arc.fishing.ReelKind.CHASE
import ru.arc.fishing.ReelKind.STRIKE
import ru.arc.fishing.ReelKind.TENSION
import ru.arc.fishing.ReelState.LOST
import ru.arc.fishing.ReelState.RUNNING
import ru.arc.fishing.ReelState.WON
import kotlin.math.abs

class ReelGameTest {
    private val plain = PlainTextComponentSerializer.plainText()
    private fun ReelGame.line() = plain.serialize(hud())
    private fun ReelGame.track() = line().split("  ")[1]

    private data class Frame(val marker: Int, val zone: IntRange)

    // Measure the actual glyph advances in the outgoing component, independently of the simulation.
    private fun ReelGame.frame(): Frame {
        var x = 0
        var band = IntRange.EMPTY
        for (code in plain.serialize(hud(packed = true)).codePoints().toArray()) {
            when (code) {
                in 0xE200..0xE203 -> x += 255
                in 0xF9F00..0xF9F09 -> x += 1 shl (code - 0xF9F00)
                in 0xF9F10..0xF9F19 -> x -= 1 shl (code - 0xF9F10)
                in 0xE210..0xE217 -> {
                    val width = if (code % 2 == 0) 40 else 56
                    band = x until x + width
                    x += width + 1
                }
                in 0xE220..0xE224 -> return Frame(x + 4, band)
            }
        }
        error("No marker in running game")
    }

    @Test
    fun `pack uses the same strike window and keeps the inputs and cue readable`() {
        for (kind in ReelKind.entries) for (help in listOf(false, true)) {
            val game = ReelGame(kind, 7, help)
            val hint = plain.serialize(game.hint(packed = true))
            assertTrue("ЛКМ/ПКМ" in hint)
            assertTrue(hint.first() in '\uE230'..'\uE232')
            repeat(80) {
                val fallback = game.line()
                val illustrated = plain.serialize(game.hud(packed = true))
                assertTrue(fallback.substringAfterLast("  ") in illustrated)
                assertTrue(fallback.none { it in '\uE200'..'\uE232' })
                val zone = illustrated.single { it in '\uE210'..'\uE217' }
                assertEquals(help, zone.code % 2 == 1)
                if (kind == STRIKE) assertEquals("Клик!" in fallback, '\uE221' in illustrated)
                assertEquals(RUNNING, game.tick())
            }
        }
    }

    @Test
    fun `players can follow the displayed cues with time to read and react`() {
        for (kind in ReelKind.entries) for (assisted in listOf(false, true)) for (seed in -8..8) {
            val game = ReelGame(kind, seed, assisted)
            val hint = plain.serialize(game.hint())
            assertTrue("ЛКМ" in hint && "ПКМ" in hint)
            assertFalse('\n' in hint)
            var state = game.click() // A premature second reel must be recoverable.
            val reactionTicks = if (assisted) 12 else 9
            var clickAt = -1
            for (age in 0..320) {
                if (state != RUNNING) break
                if (age >= 24 && age % 2 == 0 && clickAt < 0) {
                    val hud = game.line()
                    assertEquals(17, game.track().length)
                    assertEquals(1, hud.count { it == '●' })
                    if ("Клик" in hud || "Тяните" in hud) clickAt = age + reactionTicks
                }
                if (age == clickAt) {
                    game.click()
                    clickAt = -1
                }
                state = game.tick()
            }
            assertEquals(WON, state, "$kind, assisted=$assisted, seed=$seed")
            assertEquals(WON, game.click())
            assertEquals(WON, game.tick())
        }
    }

    @Test
    fun `strike accepts both visible edges on both passes and rejects the adjacent ticks`() {
        for (assisted in listOf(false, true)) {
            val game = ReelGame(STRIKE, 42, assisted)
            val zone = game.frame().zone
            assertEquals(if (assisted) 56 else 40, zone.count())
            var previous = game.frame().marker
            var crossings = 0
            repeat(100) { tick ->
                assertEquals(RUNNING, game.tick())
                val marker = game.frame().marker
                if (tick >= 12) assertTrue(abs(marker - previous) in 1..3)
                if ((marker in zone) != (previous in zone)) crossings++
                previous = marker
                val attempt = ReelGame(STRIKE, 42, assisted)
                repeat(tick + 1) { attempt.tick() }
                assertEquals(marker in zone, "Клик!" in attempt.line())
                assertEquals(if (marker in zone) WON else RUNNING, attempt.click())
                if (marker !in zone) assertTrue("Мимо" in attempt.line())
            }
            assertEquals(4, crossings)
            assertEquals(46, previous)
        }
    }

    @Test
    fun `a missed strike can be retried after a pause on the return pass`() {
        val game = ReelGame(STRIKE, 7)
        while (game.frame().marker + 3 < game.frame().zone.first) game.tick()
        assertEquals(RUNNING, game.click())
        game.tick()
        assertEquals(RUNNING, game.click())
        repeat(11) {
            game.tick()
            assertFalse("Клик" in game.line())
        }
        while (game.frame().marker in game.frame().zone) game.tick()
        repeat(60) {
            if ("Клик" in game.line()) {
                assertEquals(WON, game.click())
                return
            }
            game.tick()
        }
        error("No second strike window")
    }

    @Test
    fun `pulling through the danger zone breaks the line and duplicate input cannot pull twice`() {
        val game = ReelGame(TENSION, 0)
        var frame = game.frame()
        var danger = false
        for (tick in 0..60) {
            if (tick % 4 == 0) {
                repeat(2) { assertEquals(RUNNING, game.click()) }
                assertEquals(frame, game.frame())
            }
            if (game.tick() == LOST) break
            val next = game.frame()
            assertTrue(next.marker - frame.marker in 0..3)
            frame = next
            if (frame.marker >= 154 && "Пауза" in game.line()) danger = true
        }
        assertTrue(danger)
        assertTrue(frame.marker in 171..173)
        assertEquals("Леска порвалась", game.line())
        assertEquals(LOST, game.click())
        assertEquals(LOST, game.tick())
    }

    @Test
    fun `a pull that will reach the band does not flash another pull cue before it stops`() {
        val game = ReelGame(TENSION, 10)
        repeat(62) { age ->
            if (age == 26 || age == 38) game.click()
            game.tick()
        }
        assertTrue("Тяните" in game.line())
        game.click()
        repeat(7) {
            game.tick()
            assertTrue("Пауза" in game.line())
        }
        game.tick()
        assertTrue("Тяните" in game.line())
    }

    @Test
    fun `tension leaves time for a pull instead of flashing a cue immediately before a surge`() {
        val game = ReelGame(TENSION, 55)
        repeat(102) { age ->
            if (age in listOf(32, 62, 74, 90)) {
                if (age == 90) assertTrue("Тяните" in game.line())
                game.click()
            }
            if (age in 96..101) {
                assertTrue("Пауза" in game.line())
                assertTrue("Пауза" in plain.serialize(game.hud(packed = true)))
            }
            assertEquals(RUNNING, game.tick())
        }
        assertTrue("Рывок" in game.line())
        assertTrue("Рывок" in plain.serialize(game.hud(packed = true)))
    }

    @Test
    fun `fish reverses and the chase marker stays on the track at both extremes`() {
        val game = ReelGame(CHASE, Int.MIN_VALUE)
        assertTrue("<><" in game.track())
        fun step() {
            val before = game.frame()
            assertEquals(RUNNING, game.tick())
            val after = game.frame()
            assertTrue(abs(after.zone.first - before.zone.first) in 1..2)
            assertTrue(abs(after.marker - before.marker) <= 3)
            assertTrue(after.marker in 46..174)
        }
        repeat(42) { step() }
        assertTrue("><>" in game.track())
        assertEquals(0, game.track().indexOf('●'))
        repeat(14) {
            val before = game.frame()
            game.click()
            assertEquals(before, game.frame())
            repeat(4) { step() }
        }
        assertEquals(174, game.frame().marker)
        assertEquals(16, game.track().indexOf('●'))
        repeat(104) { step() }
        assertEquals(46, game.frame().marker)
        assertEquals(0, game.track().indexOf('●'))
    }

    @Test
    fun `progress counts exactly the ticks with the pointer inside the painted band`() {
        for ((kind, goal) in mapOf(TENSION to 64, CHASE to 80)) for (help in listOf(false, true)) {
            val game = ReelGame(kind, 7, help)
            var count = 0
            for (age in 0..200) {
                if (age % 6 == 0 && ("Тяните" in game.line() || "Клик" in game.line())) game.click()
                if (game.tick() == WON) break
                val frame = game.frame()
                val inside = frame.marker in frame.zone
                if (inside) count++
                val visible = game.track().count { it in "■≈<>" }
                assertEquals((if (help) 7 else 5) - (if (inside) 1 else 0), visible)
                assertTrue("  ${100 * count / goal}%  " in game.line())
            }
            assertEquals(goal - 1, count)
            assertEquals(WON, game.tick())
        }
    }

    @Test
    fun `idle and rapid fire expire exactly on the deadline and cannot reopen the game`() {
        for ((kind, ticks) in mapOf(STRIKE to 160, TENSION to 240, CHASE to 280)) {
            for (assisted in listOf(false, true)) for (spam in listOf(false, true)) {
                val game = ReelGame(kind, Int.MAX_VALUE, assisted)
                repeat(ticks + (if (assisted) 40 else 0) - 1) {
                    if (spam) assertEquals(RUNNING, game.click())
                    assertEquals(RUNNING, game.tick())
                }
                assertTrue(game.line().startsWith("1 с"))
                assertEquals(LOST, game.tick())
                assertEquals("Время вышло", game.line())
                assertEquals(LOST, game.click())
                assertEquals(LOST, game.tick())
            }
        }
    }
}
