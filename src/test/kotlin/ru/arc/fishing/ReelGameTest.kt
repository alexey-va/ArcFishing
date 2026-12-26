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

class ReelGameTest {
    private val plain = PlainTextComponentSerializer.plainText()
    private fun ReelGame.line() = plain.serialize(hud())
    private fun ReelGame.track() = line().split("  ")[1]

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
            val scale = ReelGame(STRIKE, 42, assisted).track()
            val left = scale.indexOf('=')
            val right = scale.lastIndexOf('=')
            assertEquals(if (assisted) 7 else 5, right - left + 1)
            for (pass in listOf(left..right, (32 - right)..(32 - left))) {
                val first = 12 + 2 * pass.first
                val last = 12 + 2 * pass.last + 1
                for (tick in listOf(first - 1, first, last, last + 1)) {
                    val game = ReelGame(STRIKE, 42, assisted)
                    repeat(tick) { game.tick() }
                    val inside = tick in first..last
                    assertEquals(inside, "Клик" in game.line())
                    assertEquals(if (inside) WON else RUNNING, game.click())
                    if (!inside) assertTrue("Мимо" in game.line())
                }
            }
        }
    }

    @Test
    fun `a missed strike can be retried after a pause on the return pass`() {
        val game = ReelGame(STRIKE, 7)
        repeat(12 + 2 * game.track().indexOf('=') - 1) { game.tick() }
        assertEquals(RUNNING, game.click())
        game.tick()
        assertEquals(RUNNING, game.click())
        repeat(12) { game.tick() }
        assertFalse("Клик" in game.line())
        repeat(32) {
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
        repeat(5) {
            assertEquals(RUNNING, game.click())
            val afterPull = game.line()
            assertEquals(RUNNING, game.click())
            assertEquals(afterPull, game.line())
            repeat(4) { game.tick() }
        }
        assertEquals(14, game.track().indexOf('●'))
        assertTrue("Пауза" in game.line())
        assertEquals(LOST, game.click())
        assertEquals("Леска порвалась", game.line())
        assertEquals(LOST, game.tick())
    }

    @Test
    fun `fish reverses and the chase marker stays on the track at both extremes`() {
        val game = ReelGame(CHASE, Int.MIN_VALUE)
        assertTrue("<><" in game.track())
        repeat(42) { game.tick() }
        assertTrue("><>" in game.track())
        assertEquals(0, game.track().indexOf('●'))
        repeat(8) {
            game.click()
            repeat(4) { game.tick() }
        }
        game.click()
        assertEquals(16, game.track().indexOf('●'))
        repeat(96) { game.tick() }
        assertEquals(0, game.track().indexOf('●'))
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
